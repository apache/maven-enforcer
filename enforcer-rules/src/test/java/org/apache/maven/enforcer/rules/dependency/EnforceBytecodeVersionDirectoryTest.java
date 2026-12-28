/*
 * Licensed to the Apache Software Foundation (ASF) under one
 * or more contributor license agreements.  See the NOTICE file
 * distributed with this work for additional information
 * regarding copyright ownership.  The ASF licenses this file
 * to you under the Apache License, Version 2.0 (the
 * "License"); you may not use this file except in compliance
 * with the License.  You may obtain a copy of the License at
 *
 *   http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing,
 * software distributed under the License is distributed on an
 * "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 * KIND, either express or implied.  See the License for the
 * specific language governing permissions and limitations
 * under the License.
 */
package org.apache.maven.enforcer.rules.dependency;

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;

import org.apache.maven.enforcer.rule.api.EnforcerLogger;
import org.apache.maven.enforcer.rule.api.EnforcerRuleException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/**
 * Directory dependencies, such as {@code target/classes} of a module in the same reactor, and nested
 * {@code META-INF/versions} entries.
 */
class EnforceBytecodeVersionDirectoryTest {

    private static final int JDK_8 = 52;

    private static final int JDK_11 = 55;

    @TempDir
    Path tempDir;

    private final EnforcerLogger log = mock(EnforcerLogger.class);

    @Test
    void failsForClassNewerThanAllowedInDirectory() throws Exception {
        Path classes = tempDir.resolve("classes");
        writeClass(classes, "com/example/Newer.class", JDK_11);

        String problem = check(classes.toFile(), Collections.emptyList(), false);

        assertEquals(
                "Restricted to JDK 8 yet com.example:a:jar:1.0 contains com/example/Newer.class targeted to JDK 11",
                problem);
    }

    @Test
    void acceptsClassWithinAllowedVersionInDirectory() throws Exception {
        Path classes = tempDir.resolve("classes");
        writeClass(classes, "com/example/Older.class", JDK_8);

        assertNull(check(classes.toFile(), Collections.emptyList(), false));
    }

    @Test
    void ignoredClassInDirectoryIsSkipped() throws Exception {
        Path classes = tempDir.resolve("classes");
        writeClass(classes, "com/example/Newer.class", JDK_11);

        assertNull(check(classes.toFile(), Collections.singletonList("com.example.Newer"), false));
    }

    @Test
    void emptyDirectoryPasses() throws Exception {
        Path empty = Files.createDirectory(tempDir.resolve("empty"));

        assertNull(check(empty.toFile(), Collections.emptyList(), false));
    }

    @Test
    void nestedMultiReleaseEntryInDirectoryIsSkippedUnlessStrict() throws Exception {
        Path classes = tempDir.resolve("classes");
        writeClass(classes, "org/gradle/internal/impldep/META-INF/versions/9/com/example/Newer.class", JDK_11);

        assertNull(check(classes.toFile(), Collections.emptyList(), false));
        assertTrue(check(classes.toFile(), Collections.emptyList(), true).contains("targeted to JDK 11"));
    }

    @Test
    void nestedMultiReleaseEntryInJarIsSkippedUnlessStrict() throws Exception {
        File jar = tempDir.resolve("a.jar").toFile();
        try (JarOutputStream out = new JarOutputStream(Files.newOutputStream(jar.toPath()))) {
            out.putNextEntry(new JarEntry("org/gradle/internal/impldep/META-INF/versions/9/com/example/Newer.class"));
            out.write(classHeader(JDK_11));
            out.closeEntry();
        }

        assertNull(check(jar, Collections.emptyList(), false));
        assertTrue(check(jar, Collections.emptyList(), true).contains("targeted to JDK 11"));
    }

    @Test
    void rootMultiReleaseEntryInDirectoryStillWarnsWhenNewerThanItsVersion() throws Exception {
        Path classes = tempDir.resolve("classes");
        writeClass(classes, "META-INF/versions/9/com/example/Newer.class", JDK_11);

        assertNull(check(classes.toFile(), Collections.emptyList(), false));
        verify(log).warn(argThat((String m) -> m.contains("Invalid bytecodeVersion")));
    }

    private String check(File file, List<String> ignoreClasses, boolean strict) throws EnforcerRuleException {
        return EnforceBytecodeVersion.performCheck(
                log,
                new EnforceBytecodeVersion.ChecksOptions(
                        "com.example:a:jar:1.0", file, ignoreClasses, JDK_8, 0, strict));
    }

    private static void writeClass(Path root, String name, int major) throws IOException {
        Path classFile = root.resolve(name);
        Files.createDirectories(classFile.getParent());
        try (OutputStream out = Files.newOutputStream(classFile)) {
            out.write(classHeader(major));
        }
    }

    private static byte[] classHeader(int major) {
        return new byte[] {(byte) 0xCA, (byte) 0xFE, (byte) 0xBA, (byte) 0xBE, 0, 0, 0, (byte) major};
    }
}
