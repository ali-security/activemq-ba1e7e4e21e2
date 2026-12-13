/**
 * Licensed to the Apache Software Foundation (ASF) under one or more
 * contributor license agreements.  See the NOTICE file distributed with
 * this work for additional information regarding copyright ownership.
 * The ASF licenses this file to You under the Apache License, Version 2.0
 * (the "License"); you may not use this file except in compliance with
 * the License.  You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.apache.activemq.transport.auto;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import javax.net.ssl.HandshakeCompletedEvent;
import javax.net.ssl.HandshakeCompletedListener;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;
import junit.framework.Test;
import junit.textui.TestRunner;

import org.apache.activemq.broker.TransportConnector;
import org.apache.activemq.openwire.OpenWireFormat;
import org.apache.activemq.openwire.OpenWireFormatFactory;
import org.apache.activemq.transport.TransportBrokerTestSupport;
import org.apache.activemq.util.ByteSequence;
import org.apache.activemq.util.Wait;

public class AutoNIOSslTransportBrokerTest extends TransportBrokerTestSupport {

    public static final String KEYSTORE_TYPE = "jks";
    public static final String PASSWORD = "password";
    public static final String SERVER_KEYSTORE = "src/test/resources/server.keystore";
    public static final String TRUST_KEYSTORE = "src/test/resources/client.keystore";

    @Override
    protected String getBindLocation() {
        return "auto+nio+ssl://localhost:0?transport.soWriteTimeout=20000";
    }

    @Override
    protected URI getBindURI() throws URISyntaxException {
        String uri = "auto+nio+ssl://localhost:0?soWriteTimeout=20000";
        uri = enabledProtocols != null ? uri + "&socket.enabledProtocols=" + enabledProtocols : uri;
        return new URI(uri);
    }

    @Override
    protected void setUp() throws Exception {
        System.setProperty("javax.net.ssl.trustStore", TRUST_KEYSTORE);
        System.setProperty("javax.net.ssl.trustStorePassword", PASSWORD);
        System.setProperty("javax.net.ssl.trustStoreType", KEYSTORE_TYPE);
        System.setProperty("javax.net.ssl.keyStore", SERVER_KEYSTORE);
        System.setProperty("javax.net.ssl.keyStorePassword", PASSWORD);
        System.setProperty("javax.net.ssl.keyStoreType", KEYSTORE_TYPE);

        maxWait = 10000;
        super.setUp();
    }

    public void testSslHandshakeRenegotiationDuringProtocolDetectionTlsv12() throws Exception {
        testSslHandshakeRenegotiationDuringProtocolDetection("TLSv1.2", false);
    }

    public void testSslFullHandshakeRenegotiationDuringProtocolDetectionTlsv12() throws Exception {
        testSslHandshakeRenegotiationDuringProtocolDetection("TLSv1.2", true);
    }

    /**
     * Starts a handshake update (a renegotiation for TLSv1.2) before enough application
     * data has been sent to detect the wire protocol, so the update has to be handled by
     * the AutoInitNioSSLTransport. Part of the protocol header is sent while the handshake
     * is still in progress. The broker must process the handshake update (NEED_TASK,
     * NEED_WRAP, FINISHED) and the application data received during the handshake instead
     * of leaving the connection stuck, and must then still detect the protocol and accept
     * the connection.
     */
    protected void testSslHandshakeRenegotiationDuringProtocolDetection(String protocol, boolean fullHandshake) throws Exception {
        final TransportConnector autoConnector = broker.getTransportConnectorByScheme(getBindURI().getScheme());
        final SSLSocket socket = (SSLSocket) SSLSocketFactory.getDefault().createSocket("localhost",
                autoConnector.getConnectUri().getPort());
        try {
            socket.setEnabledProtocols(new String[] {protocol});

            // Complete the initial handshake without sending any application data,
            // the broker is now waiting for the bytes used to detect the protocol
            socket.startHandshake();
            assertEquals(protocol, socket.getSession().getProtocol());
            if (fullHandshake) {
                // prevent session resumption so a full handshake is negotiated
                socket.getSession().invalidate();
            }

            final CountDownLatch handshakeUpdated = new CountDownLatch(1);
            socket.addHandshakeCompletedListener(new HandshakeCompletedListener() {
                @Override
                public void handshakeCompleted(HandshakeCompletedEvent event) {
                    handshakeUpdated.countDown();
                }
            });

            // The client only processes the broker handshake messages while reading
            final AtomicInteger bytesReceived = new AtomicInteger();
            final InputStream in = socket.getInputStream();
            Thread reader = new Thread(new Runnable() {
                @Override
                public void run() {
                    byte[] buffer = new byte[1024];
                    try {
                        int read;
                        while ((read = in.read(buffer)) != -1) {
                            bytesReceived.addAndGet(read);
                        }
                    } catch (IOException e) {
                        // socket closed
                    }
                }
            }, "AutoNIOSslTransportBrokerTest-reader");
            reader.setDaemon(true);
            reader.start();

            OpenWireFormat wireFormat = (OpenWireFormat) new OpenWireFormatFactory().createWireFormat();
            ByteSequence wireFormatInfo = wireFormat.marshal(wireFormat.getPreferedWireFormatInfo());
            OutputStream out = socket.getOutputStream();

            // Trigger the handshake update during protocol detection and send part of
            // the protocol header (less than needed to detect the protocol) while
            // the handshake is in progress
            socket.startHandshake();
            out.write(wireFormatInfo.getData(), wireFormatInfo.getOffset(), 4);
            out.flush();

            assertTrue("Broker did not process the handshake update during protocol detection",
                    handshakeUpdated.await(10, TimeUnit.SECONDS));

            // Send the rest and make sure the broker can still detect the protocol and accept the connection
            out.write(wireFormatInfo.getData(), wireFormatInfo.getOffset() + 4, wireFormatInfo.getLength() - 4);
            out.flush();

            assertTrue("Broker did not accept the connection after the handshake update", Wait.waitFor(new Wait.Condition() {
                @Override
                public boolean isSatisified() throws Exception {
                    return autoConnector.getConnections().size() == 1 && bytesReceived.get() > 0;
                }
            }, 10000, 10));
        } finally {
            socket.close();
        }
    }

    public static Test suite() {
        return suite(AutoNIOSslTransportBrokerTest.class);
    }

    public static void main(String[] args) {
        TestRunner.run(suite());
    }

}
