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
package org.apache.activemq.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.io.IOException;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.net.URI;
import java.util.Collections;
import java.util.concurrent.atomic.AtomicInteger;

import javax.net.ServerSocketFactory;

import org.apache.activemq.broker.BrokerFactory;
import org.apache.activemq.broker.BrokerFactoryHandler;
import org.apache.activemq.broker.region.group.CachedMessageGroupMapFactory;
import org.apache.activemq.broker.region.group.GroupFactoryFinder;
import org.apache.activemq.broker.region.group.MessageGroupMap;
import org.apache.activemq.broker.region.group.MessageGroupMapFactory;
import org.apache.activemq.broker.region.group.SimpleMessageGroupMap;
import org.apache.activemq.openwire.OpenWireFormatFactory;
import org.apache.activemq.transport.auto.AutoTcpTransportServer;
import org.apache.activemq.transport.tcp.TcpTransportFactory;
import org.apache.activemq.util.osgi.Activator;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.wiring.BundleWiring;

/**
 * Verifies that the keys used by the broker to look up implementations through
 * a {@link FactoryFinder} cannot walk the classpath outside of the configured
 * service directory.
 */
public class FactoryFinderPathTraversalTest {

    private static final String SEPARATORS_MSG = "Provided key may not contain path separators";
    private static final String ESCAPES_MSG = "Provided key escapes the FactoryFinder configured directory";

    // Service file outside of any FactoryFinder directory that points to TrackingFactory.
    // Every FactoryFinder directory used by the broker is 6 levels deep, so walking
    // up 6 levels reaches the root of the classpath.
    private static final String TRAVERSAL_KEY = "../../../../../../org/apache/activemq/util/factory-finder-traversal";

    private AutoTcpTransportServer server;

    @Before
    public void setUp() throws Exception {
        TrackingFactory.INSTANCES.set(0);
        server = new AutoTcpTransportServer(new TcpTransportFactory(), new URI("auto://localhost:0"),
                ServerSocketFactory.getDefault(), null, null);
    }

    @After
    public void tearDown() throws Exception {
        assertEquals("a class outside of the configured directory was instantiated",
                0, TrackingFactory.INSTANCES.get());
    }

    @Test
    public void testBrokerFactoryPathTraversal() throws Exception {
        assertRejected(SEPARATORS_MSG, new Lookup() {
            @Override
            public Object lookup() throws Exception {
                return BrokerFactory.createBrokerFactoryHandler(TRAVERSAL_KEY);
            }
        });
        assertRejected(SEPARATORS_MSG, new Lookup() {
            @Override
            public Object lookup() throws Exception {
                return BrokerFactory.createBrokerFactoryHandler("../groups/simple");
            }
        });
        assertRejected(SEPARATORS_MSG, new Lookup() {
            @Override
            public Object lookup() throws Exception {
                return BrokerFactory.createBrokerFactoryHandler("..\\groups\\simple");
            }
        });
        assertRejected(ESCAPES_MSG, new Lookup() {
            @Override
            public Object lookup() throws Exception {
                return BrokerFactory.createBrokerFactoryHandler("..");
            }
        });

        // valid keys still work
        BrokerFactoryHandler handler = BrokerFactory.createBrokerFactoryHandler("broker");
        assertNotNull(handler);
    }

    @Test
    public void testGroupFactoryFinderPathTraversal() throws Exception {
        assertRejected(SEPARATORS_MSG, new Lookup() {
            @Override
            public Object lookup() throws Exception {
                return GroupFactoryFinder.createMessageGroupMapFactory(TRAVERSAL_KEY);
            }
        });
        assertRejected(SEPARATORS_MSG, new Lookup() {
            @Override
            public Object lookup() throws Exception {
                return GroupFactoryFinder.createMessageGroupMapFactory(TRAVERSAL_KEY + "?cacheSize=10");
            }
        });
        // resolves back into the groups directory but still uses a path separator
        assertRejected(SEPARATORS_MSG, new Lookup() {
            @Override
            public Object lookup() throws Exception {
                return GroupFactoryFinder.createMessageGroupMapFactory("../groups/cached");
            }
        });
        assertRejected(ESCAPES_MSG, new Lookup() {
            @Override
            public Object lookup() throws Exception {
                return GroupFactoryFinder.createMessageGroupMapFactory("..");
            }
        });

        // valid keys still work
        MessageGroupMapFactory factory = GroupFactoryFinder.createMessageGroupMapFactory("cached?cacheSize=10");
        assertTrue(factory instanceof CachedMessageGroupMapFactory);
        assertEquals(10, ((CachedMessageGroupMapFactory) factory).getCacheSize());
    }

    @Test
    public void testAutoTransportWireFormatPathTraversal() throws Exception {
        assertRejected(SEPARATORS_MSG, new Lookup() {
            @Override
            public Object lookup() throws Exception {
                return server.findWireFormatFactory(TRAVERSAL_KEY, null);
            }
        });
        assertRejected(SEPARATORS_MSG, new Lookup() {
            @Override
            public Object lookup() throws Exception {
                return server.findWireFormatFactory("../transport/auto", null);
            }
        });
        assertRejected(ESCAPES_MSG, new Lookup() {
            @Override
            public Object lookup() throws Exception {
                return server.findWireFormatFactory("..", null);
            }
        });

        // valid keys still work
        assertTrue(server.findWireFormatFactory("default", null) instanceof OpenWireFormatFactory);
    }

    @Test
    public void testAutoTransportTransportFactoryPathTraversal() throws Exception {
        assertRejected(SEPARATORS_MSG, new Lookup() {
            @Override
            public Object lookup() throws Exception {
                return server.findTransportFactory(TRAVERSAL_KEY, null);
            }
        });
        assertRejected(SEPARATORS_MSG, new Lookup() {
            @Override
            public Object lookup() throws Exception {
                return server.findTransportFactory("../broker/broker", null);
            }
        });
        assertRejected(ESCAPES_MSG, new Lookup() {
            @Override
            public Object lookup() throws Exception {
                return server.findTransportFactory("..", null);
            }
        });

        // valid keys still work, an empty scheme maps to tcp
        assertTrue(server.findTransportFactory("", null) instanceof TcpTransportFactory);
    }

    // The OSGi ObjectFactory is shared by every FactoryFinder so it validates the full path
    @Test
    public void testOsgiObjectFactoryPathTraversal() throws Exception {
        final FactoryFinder.ObjectFactory previous = FactoryFinder.getObjectFactory();
        final OsgiStub osgi = new OsgiStub();
        final Activator activator = new Activator();
        activator.start(osgi.context);
        try {
            assertActivatorRejected(activator, "META-INF/services/org/apache/activemq/broker/" + TRAVERSAL_KEY);
            assertActivatorRejected(activator, "META-INF/services/org/apache/activemq/transport/frametranslator/../../transport/tcp");
            assertActivatorRejected(activator, "META-INF/services/org/apache/activemq/web/view/..\\..\\transport\\tcp");
            assertActivatorRejected(activator, "META-INF/services/org/apache/activemq/transport/..");

            // valid paths are still resolved through the registered bundle
            assertTrue(activator.create("META-INF/services/org/apache/activemq/broker/broker") instanceof BrokerFactoryHandler);
        } finally {
            activator.stop(osgi.context);
            FactoryFinder.setObjectFactory(previous);
        }
    }

    private static void assertActivatorRejected(Activator activator, String path) throws Exception {
        try {
            activator.create(path);
            fail("should have failed instantiation of " + path);
        } catch (InstantiationException e) {
            assertEquals(ESCAPES_MSG, e.getMessage());
        }
    }

    private static void assertRejected(String expectedMessage, Lookup lookup) throws Exception {
        try {
            Object result = lookup.lookup();
            fail("path traversal should have been rejected but loaded " + result);
        } catch (IOException e) {
            Throwable cause = e.getCause();
            assertTrue("unexpected cause: " + cause, cause instanceof InstantiationException);
            assertEquals(expectedMessage, cause.getMessage());
        }
    }

    private interface Lookup {
        Object lookup() throws Exception;
    }

    /**
     * Minimal OSGi environment with a single bundle that resolves resources and
     * classes from the test class path.
     */
    private static final class OsgiStub implements InvocationHandler {
        private final ClassLoader loader = FactoryFinderPathTraversalTest.class.getClassLoader();
        private final Bundle bundle = (Bundle) Proxy.newProxyInstance(loader, new Class<?>[] {Bundle.class}, this);
        private final BundleWiring wiring = (BundleWiring) Proxy.newProxyInstance(loader, new Class<?>[] {BundleWiring.class}, this);
        private final BundleContext context = (BundleContext) Proxy.newProxyInstance(loader, new Class<?>[] {BundleContext.class}, this);

        @Override
        public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
            switch (method.getName()) {
                case "getBundle":
                    return bundle;
                case "getBundles":
                    return new Bundle[] {bundle};
                case "getBundleId":
                    return 1L;
                case "getState":
                    return Bundle.ACTIVE;
                case "adapt":
                    return BundleWiring.class.equals(args[0]) ? wiring : null;
                case "getCapabilities":
                case "getRequiredWires":
                    return Collections.emptyList();
                case "getResource":
                    return loader.getResource((String) args[0]);
                case "loadClass":
                    return loader.loadClass((String) args[0]);
                case "hashCode":
                    return System.identityHashCode(proxy);
                case "equals":
                    return proxy == args[0];
                case "toString":
                    return "OsgiStub " + method.getDeclaringClass().getSimpleName();
                default:
                    return null;
            }
        }
    }

    /**
     * Implementation referenced by a service file that lives outside of every
     * FactoryFinder directory. It must never be instantiated through a FactoryFinder key.
     */
    public static class TrackingFactory implements MessageGroupMapFactory {

        static final AtomicInteger INSTANCES = new AtomicInteger();

        public TrackingFactory() {
            INSTANCES.incrementAndGet();
        }

        @Override
        public MessageGroupMap createMessageGroupMap() {
            return new SimpleMessageGroupMap();
        }
    }
}
