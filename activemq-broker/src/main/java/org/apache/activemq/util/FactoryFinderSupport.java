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

import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * Validates the keys and service paths that are used to look up
 * implementations through a {@link FactoryFinder}, so that a key can only
 * select a service file that lives inside the directory the
 * {@link FactoryFinder} was configured with.
 *
 * @see <a href="https://nvd.nist.gov/vuln/detail/CVE-2026-33227">CVE-2026-33227</a>
 */
public final class FactoryFinderSupport {

    private FactoryFinderSupport() {
    }

    /**
     * Validates that the given key can be safely appended to the given
     * {@link FactoryFinder} path.
     *
     * @param path the directory the {@link FactoryFinder} searches for impls
     * @param key the key used to select the impl
     * @throws InstantiationException if the key contains path separators or
     *         escapes the configured directory
     */
    public static void validateKey(final String path, final String key) throws InstantiationException {
        resolvePath(path, key);
    }

    /**
     * Validates a full service path (the configured {@link FactoryFinder}
     * directory with the key already appended) as handed to a
     * {@link FactoryFinder.ObjectFactory}. The path may not contain any
     * relative ".." sections that would walk out of the configured directory.
     *
     * @param path the full service path
     * @throws InstantiationException if the path contains relative ".." sections
     */
    public static void validateServicePath(final String path) throws InstantiationException {
        if (path == null) {
            return;
        }
        // Check for forward and backslash separated ".." sections
        for (String segment : path.split("[/\\\\]")) {
            if ("..".equals(segment)) {
                throw new InstantiationException("Provided key escapes the FactoryFinder configured directory");
            }
        }
    }

    static String resolvePath(final String path, final String key) throws InstantiationException {
        // Validate the key has no path separators
        if (containsPathSeparators(key)) {
            throw new InstantiationException("Provided key may not contain path separators");
        }

        // Normalize the base path with the given key. This
        // will resolve/remove any relative ".." sections of the path.
        // Example: "/dir1/dir2/dir3/../file" becomes "/dir1/dir2/file"
        final Path basePath;
        final Path resolvedPath;
        try {
            basePath = Paths.get(path);
            resolvedPath = basePath.resolve(key).normalize();
        } catch (InvalidPathException e) {
            InstantiationException ie = new InstantiationException("Provided key is not a valid path: " + e.getMessage());
            ie.initCause(e);
            throw ie;
        }

        // Validate the resolved path is still within the original defined
        // root path and throw an error of it is not.
        if (!resolvedPath.startsWith(basePath)) {
            throw new InstantiationException("Provided key escapes the FactoryFinder configured directory");
        }

        // replace any backslashes with forward slashes (may happen in some Windows versions)
        return resolvedPath.toString().replace("\\", "/");
    }

    public static boolean containsPathSeparators(String str) {
        // Check for forward and backslash
        return str.contains("/") || str.contains("\\");
    }
}
