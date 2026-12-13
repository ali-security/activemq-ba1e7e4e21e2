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
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;

public class FactoryFinderSupportTest {

    private static final String TRANSPORT_FACTORY_PATH = "META-INF/services/org/apache/activemq/transport/";

    // Test path traversal attempts will throw an error
    @Test
    public void testPathTraversal() throws Exception {
        try {
            FactoryFinderSupport.validateKey(TRANSPORT_FACTORY_PATH, "../../tcp");
            fail("should have failed instantiation");
        } catch (InstantiationException e) {
            assertEquals("Provided key may not contain path separators",
                    e.getMessage());
        }
    }

    // Test path traversal attempts will throw an error
    @Test
    public void testPathTraversal2() throws Exception {
        try {
            FactoryFinderSupport.validateKey(TRANSPORT_FACTORY_PATH, "..");
            fail("should have failed instantiation");
        } catch (InstantiationException e) {
            assertEquals("Provided key escapes the FactoryFinder configured directory",
                    e.getMessage());
        }
    }

    @Test
    public void testPathTraversal3() throws Exception {
        // test backslashes as well
        try {
            FactoryFinderSupport.validateKey(TRANSPORT_FACTORY_PATH, "..\\..\\tcp");
            fail("should have failed instantiation");
        } catch (InstantiationException e) {
            assertEquals("Provided key may not contain path separators",
                    e.getMessage());
        }
    }

    @Test
    public void testValidKeys() throws Exception {
        assertEquals(TRANSPORT_FACTORY_PATH + "tcp",
                FactoryFinderSupport.resolvePath(TRANSPORT_FACTORY_PATH, "tcp"));
        assertEquals(TRANSPORT_FACTORY_PATH + "auto+nio+ssl",
                FactoryFinderSupport.resolvePath(TRANSPORT_FACTORY_PATH, "auto+nio+ssl"));
        // should not contain backslashes, even on Windows
        assertFalse(FactoryFinderSupport.resolvePath(TRANSPORT_FACTORY_PATH, "tcp").contains("\\"));

        FactoryFinderSupport.validateKey(TRANSPORT_FACTORY_PATH, "tcp");
        FactoryFinderSupport.validateKey(TRANSPORT_FACTORY_PATH, "nio+ssl");
    }

    @Test
    public void testBackslashReplace() throws Exception {
        // Forward slashes are usually used but this test uses backslashes to
        // test that resolvePath() will replace any backslashes
        String backslashPath = TRANSPORT_FACTORY_PATH.replace("/", "\\");
        FactoryFinderSupport.validateKey(backslashPath, "tcp");
        // should not contain backslashes
        assertFalse(FactoryFinderSupport.resolvePath(backslashPath, "tcp").contains("\\"));
    }

    @Test
    public void testContainsPathSeparators() {
        assertTrue(FactoryFinderSupport.containsPathSeparators("../tcp"));
        assertTrue(FactoryFinderSupport.containsPathSeparators("..\\tcp"));
        assertFalse(FactoryFinderSupport.containsPathSeparators("tcp"));
        assertFalse(FactoryFinderSupport.containsPathSeparators(".."));
    }

    // Full service paths handed to an ObjectFactory may not walk out of
    // the configured directory
    @Test
    public void testServicePathTraversal() throws Exception {
        assertServicePathEscapes(TRANSPORT_FACTORY_PATH + "../../tcp");
        assertServicePathEscapes(TRANSPORT_FACTORY_PATH + "..");
        assertServicePathEscapes(TRANSPORT_FACTORY_PATH + "..\\..\\tcp");
        assertServicePathEscapes(TRANSPORT_FACTORY_PATH.replace("/", "\\") + "..\\tcp");

        // valid paths are accepted
        FactoryFinderSupport.validateServicePath(TRANSPORT_FACTORY_PATH + "tcp");
        FactoryFinderSupport.validateServicePath(TRANSPORT_FACTORY_PATH + "nio+ssl");
        FactoryFinderSupport.validateServicePath(TRANSPORT_FACTORY_PATH + "..tcp");
    }

    private static void assertServicePathEscapes(String path) {
        try {
            FactoryFinderSupport.validateServicePath(path);
            fail("should have failed instantiation of " + path);
        } catch (InstantiationException e) {
            assertEquals("Provided key escapes the FactoryFinder configured directory",
                    e.getMessage());
        }
    }
}
