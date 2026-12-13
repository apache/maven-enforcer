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

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

import org.apache.maven.enforcer.rule.api.EnforcerLogger;
import org.apache.maven.enforcer.rules.checksum.NormalizeLineSeparatorReader.LineSeparator;
import org.apache.maven.project.MavenProject;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.mockito.Mockito.when;

/**
 * Test the "RequireTextFileChecksum" rule
 */
@ExtendWith(MockitoExtension.class)
class TestRequireTextFileChecksum {

    @Mock
    private MavenProject project;

    @Mock
    private EnforcerLogger log;

    @InjectMocks
    private RequireTextFileChecksum rule;

    @TempDir
    private Path temporaryFolder;

    @BeforeEach
    void setup() {
        rule.setLog(log);
    }

    @Test
    void testFileChecksumMd5NormalizedFromUnixToWindows() throws Exception {
        Path path = Files.createTempFile(temporaryFolder, "junit", null);
        Files.write(path, "line1\nline2\n".getBytes(StandardCharsets.UTF_8));

        rule.setFile(path.toFile());
        rule.setChecksum("c6242222cf6ccdb15a43e0e5b1a08810");
        rule.setType("md5");
        rule.setNormalizeLineSeparatorTo(LineSeparator.WINDOWS);
        rule.setEncoding(StandardCharsets.US_ASCII.name());

        rule.execute();
    }

    @Test
    void testFileChecksumMd5NormalizedFromWindowsToWindows() throws Exception {
        Path path = Files.createTempFile(temporaryFolder, "junit", null);
        Files.write(path, "line1\r\nline2\r\n".getBytes(StandardCharsets.UTF_8));

        rule.setFile(path.toFile());
        rule.setChecksum("c6242222cf6ccdb15a43e0e5b1a08810");
        rule.setType("md5");
        rule.setNormalizeLineSeparatorTo(LineSeparator.WINDOWS);
        rule.setEncoding(StandardCharsets.US_ASCII.name());

        rule.execute();
    }

    @Test
    void testFileChecksumMd5NormalizedFromWindowsToUnix() throws Exception {
        Path path = Files.createTempFile(temporaryFolder, "junit", null);
        Files.write(path, "line1\r\nline2\r\n".getBytes(StandardCharsets.UTF_8));

        rule.setFile(path.toFile());
        rule.setChecksum("4fcc82a88ee38e0aa16c17f512c685c9");
        rule.setType("md5");
        rule.setNormalizeLineSeparatorTo(LineSeparator.UNIX);
        rule.setEncoding(StandardCharsets.US_ASCII.name());

        rule.execute();
    }

    @Test
    void testFileChecksumMd5NormalizedFromUnixToUnix() throws Exception {
        Path path = Files.createTempFile(temporaryFolder, "junit", null);
        Files.write(path, "line1\nline2\n".getBytes(StandardCharsets.UTF_8));

        rule.setFile(path.toFile());
        rule.setChecksum("4fcc82a88ee38e0aa16c17f512c685c9");
        rule.setType("md5");
        rule.setNormalizeLineSeparatorTo(LineSeparator.UNIX);
        rule.setEncoding(StandardCharsets.US_ASCII.name());

        rule.execute();
    }

    @Test
    void testFileChecksumMd5NormalizedWithMissingFileCharsetParameter() throws Exception {
        Path path = Files.createTempFile(temporaryFolder, "junit", null);
        Files.write(path, "line1\nline2\n".getBytes(StandardCharsets.UTF_8));

        when(project.getProperties()).thenReturn(new Properties());

        rule.setFile(path.toFile());
        rule.setChecksum("4fcc82a88ee38e0aa16c17f512c685c9");
        rule.setType("md5");
        rule.setNormalizeLineSeparatorTo(LineSeparator.UNIX);

        rule.execute();
        // Name is not unique. Therefore compare generated charset.
        Assertions.assertEquals(Charset.defaultCharset(), rule.getEncoding());
    }
}
