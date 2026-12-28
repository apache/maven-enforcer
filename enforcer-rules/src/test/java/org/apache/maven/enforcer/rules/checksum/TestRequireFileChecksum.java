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
package org.apache.maven.enforcer.rules.checksum;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.apache.maven.enforcer.rule.api.EnforcerRuleException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Test the "RequireFileChecksum" rule
 *
 * @author Lyubomyr Shaydariv
 */
class TestRequireFileChecksum {

    private final RequireFileChecksum rule = new RequireFileChecksum();

    @TempDir
    private Path temporaryFolder;

    @Test
    void testFileChecksumMd5() throws Exception {
        Path path = Files.createTempFile(temporaryFolder, "junit", null);
        Files.write(path, "message".getBytes(StandardCharsets.UTF_8));

        rule.setFile(path.toFile());
        rule.setChecksum("78e731027d8fd50ed642340b7c9a63b3");
        rule.setType("md5");

        rule.execute();
    }

    @Test
    void testFileChecksumMd5UpperCase() throws Exception {
        Path path = Files.createTempFile(temporaryFolder, "junit", null);
        Files.write(path, "message".getBytes(StandardCharsets.UTF_8));

        rule.setFile(path.toFile());
        rule.setChecksum("78E731027D8FD50ED642340B7C9A63B3");
        rule.setType("md5");

        rule.execute();
    }

    @Test
    void testFileChecksumMd5GivenFileDoesNotExistFailure() {
        File f = new File("nonExistent");
        Throwable exception = assertThrows(EnforcerRuleException.class, () -> {
            rule.setFile(f);
            rule.setChecksum("78e731027d8fd50ed642340b7c9a63b3");
            rule.setType("md5");

            rule.execute();
        });
        assertTrue(exception.getMessage().contains("File does not exist: " + f.getAbsolutePath()));
    }

    @Test
    void testFileChecksumMd5GivenFileDoesNotExistFailureWithMessage() {
        File f = new File("nonExistent");
        String configuredMessage = "testMessageFileDoesNotExist";
        Throwable exception = assertThrows(EnforcerRuleException.class, () -> {
            rule.setFile(f);
            rule.setChecksum("78e731027d8fd50ed642340b7c9a63b3");
            rule.setType("md5");
            rule.setNonexistentFileMessage(configuredMessage);

            rule.execute();
        });
        assertTrue(exception.getMessage().contains(configuredMessage));
    }

    @Test
    void testFileChecksumMd5GivenFileIsNotReadableFailure() throws Exception {
        File t = Files.createTempFile(temporaryFolder, "junit", null).toFile();
        File f = new File(t.getAbsolutePath()) {
            private static final long serialVersionUID = 6987790643999338089L;

            @Override
            public boolean canRead() {
                return false;
            }
        };
        Throwable exception = assertThrows(EnforcerRuleException.class, () -> {
            rule.setFile(f);
            rule.setChecksum("78e731027d8fd50ed642340b7c9a63b3");
            rule.setType("md5");

            rule.execute();
        });
        assertTrue(exception.getMessage().contains("Cannot read file: " + f.getAbsolutePath()));
    }

    @Test
    void testFileChecksumMd5GivenFileIsADirectoryFailure() {
        File f = temporaryFolder.toFile();
        Throwable exception = assertThrows(EnforcerRuleException.class, () -> {
            rule.setFile(f);
            rule.setChecksum("78e731027d8fd50ed642340b7c9a63b3");
            rule.setType("md5");

            rule.execute();
        });
        assertTrue(
                exception.getMessage().contains("Cannot calculate the checksum of directory: " + f.getAbsolutePath()));
    }

    @Test
    void testFileChecksumMd5NoFileSpecifiedFailure() {
        Throwable exception = assertThrows(EnforcerRuleException.class, () -> {
            rule.setChecksum("78e731027d8fd50ed642340b7c9a63b3");
            rule.setType("md5");

            rule.execute();
        });
        assertTrue(exception.getMessage().contains("Input file unspecified"));
    }

    @Test
    void testFileChecksumMd5NoChecksumSpecifiedFailure() {
        Throwable exception = assertThrows(EnforcerRuleException.class, () -> {
            File f = Files.createTempFile(temporaryFolder, "junit", null).toFile();

            rule.setFile(f);
            rule.setType("md5");

            rule.execute();
        });
        assertTrue(exception.getMessage().contains("Checksum unspecified"));
    }

    @Test
    void testFileChecksumMd5NoTypeSpecifiedFailure() {
        Throwable exception = assertThrows(EnforcerRuleException.class, () -> {
            File f = Files.createTempFile(temporaryFolder, "junit", null).toFile();

            rule.setFile(f);
            rule.setChecksum("78e731027d8fd50ed642340b7c9a63b3");

            rule.execute();
        });
        assertTrue(exception.getMessage().contains("Hash type unspecified"));
    }

    @Test
    void testFileChecksumMd5ChecksumMismatchFailure() throws Exception {
        Path path = Files.createTempFile(temporaryFolder, "junit", null);
        Throwable exception = assertThrows(EnforcerRuleException.class, () -> {
            Files.write(path, "message".getBytes(StandardCharsets.UTF_8));

            rule.setFile(path.toFile());
            rule.setChecksum("ffeeddccbbaa99887766554433221100");
            rule.setType("md5");

            rule.execute();
        });
        assertTrue(exception
                .getMessage()
                .contains("md5 hash of " + path.toAbsolutePath()
                        + " was 78e731027d8fd50ed642340b7c9a63b3 but expected ffeeddccbbaa99887766554433221100"));
    }

    @Test
    void testFileChecksumMd5ChecksumMismatchFailureWithMessage() {
        String configuredMessage = "testMessage";
        Throwable exception = assertThrows(EnforcerRuleException.class, () -> {
            Path path = Files.createTempFile(temporaryFolder, "junit", null);
            Files.write(path, "message".getBytes(StandardCharsets.UTF_8));

            rule.setFile(path.toFile());
            rule.setChecksum("ffeeddccbbaa99887766554433221100");
            rule.setType("md5");
            rule.setMessage(configuredMessage);

            rule.execute();
        });
        assertTrue(exception.getMessage().contains(configuredMessage));
    }

    @Test
    void testFileChecksumSha1() throws Exception {
        Path path = Files.createTempFile(temporaryFolder, "junit", null);
        Files.write(path, "message".getBytes(StandardCharsets.UTF_8));

        rule.setFile(path.toFile());
        rule.setChecksum("6f9b9af3cd6e8b8a73c2cdced37fe9f59226e27d");
        rule.setType("sha1");

        rule.execute();
    }

    @Test
    void testFileChecksumSha256() throws Exception {
        Path path = Files.createTempFile(temporaryFolder, "junit", null);
        Files.write(path, "message".getBytes(StandardCharsets.UTF_8));

        rule.setFile(path.toFile());
        rule.setChecksum("ab530a13e45914982b79f9b7e3fba994cfd1f3fb22f71cea1afbf02b460c6d1d");
        rule.setType("sha256");

        rule.execute();
    }

    @Test
    void testFileChecksumSha384() throws Exception {
        Path path = Files.createTempFile(temporaryFolder, "junit", null);
        Files.write(path, "message".getBytes(StandardCharsets.UTF_8));

        rule.setFile(path.toFile());
        rule.setChecksum(
                "353eb7516a27ef92e96d1a319712d84b902eaa828819e53a8b09af7028103a9978ba8feb6161e33c3619c5da4c4666a5");
        rule.setType("sha384");

        rule.execute();
    }

    @Test
    void testFileChecksumSha512() throws Exception {
        Path path = Files.createTempFile(temporaryFolder, "junit", null);
        Files.write(path, "message".getBytes(StandardCharsets.UTF_8));

        rule.setFile(path.toFile());
        rule.setChecksum(
                "f8daf57a3347cc4d6b9d575b31fe6077e2cb487f60a96233c08cb479dbf31538cc915ec6d48bdbaa96ddc1a16db4f4f96f37276cfcb3510b8246241770d5952c");
        rule.setType("sha512");

        rule.execute();
    }
}
