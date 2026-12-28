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

import java.util.Collections;

import org.apache.maven.enforcer.rule.api.EnforcerLogger;
import org.apache.maven.enforcer.rule.api.EnforcerRuleException;
import org.apache.maven.enforcer.rules.utils.DependencyNodeBuilder;
import org.apache.maven.execution.MavenSession;
import org.apache.maven.model.Dependency;
import org.apache.maven.model.DependencyManagement;
import org.apache.maven.model.InputLocation;
import org.apache.maven.model.InputSource;
import org.apache.maven.model.Model;
import org.apache.maven.model.Parent;
import org.apache.maven.project.MavenProject;
import org.eclipse.aether.DefaultRepositorySystemSession;
import org.eclipse.aether.artifact.DefaultArtifactType;
import org.eclipse.aether.graph.DependencyNode;
import org.eclipse.aether.util.artifact.DefaultArtifactTypeRegistry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RequireUpperBoundDepsTest {

    @Mock
    private ResolverUtil resolverUtil;

    @Mock
    private MavenProject project;

    @Mock
    private MavenSession session;

    @InjectMocks
    private RequireUpperBoundDeps rule;

    @Test
    void testRule() throws Exception {

        rule.setLog(mock(EnforcerLogger.class));

        when(resolverUtil.resolveTransitiveDependenciesVerbose(anyList()))
                .thenReturn(new DependencyNodeBuilder()
                        .withType(DependencyNodeBuilder.Type.POM)
                        .withChildNode(new DependencyNodeBuilder()
                                .withArtifactId("childA")
                                .withVersion("1.0.0")
                                .build())
                        .withChildNode(new DependencyNodeBuilder()
                                .withArtifactId("childA")
                                .withVersion("2.0.0")
                                .build())
                        .build());

        assertThatCode(rule::execute)
                .isInstanceOf(EnforcerRuleException.class)
                .hasMessageContaining("default-group:childA:1.0.0:classifier")
                .hasMessageContaining("default-group:childA:2.0.0:classifier")
                .hasMessageContaining("<groupId>default-group</groupId>")
                .hasMessageContaining("<artifactId>childA</artifactId>")
                .hasMessageContaining("<version>2.0.0</version>")
                .hasMessageContaining("<classifier>classifier</classifier>");
    }

    @Test
    void testManagedVersion() throws Exception {

        rule.setLog(mock(EnforcerLogger.class));

        when(resolverUtil.resolveTransitiveDependenciesVerbose(anyList()))
                .thenReturn(new DependencyNodeBuilder()
                        .withType(DependencyNodeBuilder.Type.POM)
                        .withChildNode(new DependencyNodeBuilder()
                                .withArtifactId("childA")
                                .withVersion("1.0.0")
                                .withPremanagedVersion("2.0.0")
                                .build())
                        .build());

        assertThatCode(rule::execute)
                .isInstanceOf(EnforcerRuleException.class)
                .hasMessageContaining("default-group:childA:1.0.0:classifier (version managed from 2.0.0)")
                .hasMessageContaining("<groupId>default-group</groupId>")
                .hasMessageContaining("<artifactId>childA</artifactId>")
                .hasMessageContaining("<version>2.0.0</version>");
    }

    @Test
    void testManagedVersionAboveEveryRequestedVersion() throws Exception {
        rule.setLog(mock(EnforcerLogger.class));
        rule.setFailWhenManagedVersionIsAboveRequested(true);
        when(resolverUtil.resolveTransitiveDependenciesVerbose(anyList()))
                .thenReturn(buildTreeRequestingUtil("1.4", "1.7", "2.0"));
        manageUtil("2.0", "default-group:project:1.0");

        assertThatCode(rule::execute)
                .isInstanceOf(EnforcerRuleException.class)
                .hasMessageContaining("Require upper bound dependencies error for default-group:util:2.0:classifier. "
                        + "The managed version is above every requested version.")
                .hasMessageContaining("default-group:util:2.0:classifier (version managed from 1.4)")
                .hasMessageContaining("default-group:util:2.0:classifier (version managed from 1.7)")
                .hasMessageContaining(
                        "To fix this, lower the managed version, or override it if it is inherited, in your "
                                + "<dependencyManagement> section:")
                .hasMessageContaining("<version>1.7</version>");
    }

    @Test
    void testManagedVersionEqualToHighestRequestedVersion() throws Exception {
        rule.setLog(mock(EnforcerLogger.class));
        rule.setFailWhenManagedVersionIsAboveRequested(true);
        when(resolverUtil.resolveTransitiveDependenciesVerbose(anyList()))
                .thenReturn(buildTreeRequestingUtil("1.4", "1.7", "1.7"));
        manageUtil("1.7", "default-group:project:1.0");

        assertThatCode(rule::execute).doesNotThrowAnyException();
    }

    @Test
    void testManagedVersionAboveEveryRequestedVersionWithoutOption() throws Exception {
        rule.setLog(mock(EnforcerLogger.class));
        when(resolverUtil.resolveTransitiveDependenciesVerbose(anyList()))
                .thenReturn(buildTreeRequestingUtil("1.4", "1.7", "2.0"));

        assertThatCode(rule::execute).doesNotThrowAnyException();
    }

    @Test
    void testManagedVersionAboveEveryRequestedVersionInParent() throws Exception {
        rule.setLog(mock(EnforcerLogger.class));
        rule.setFailWhenManagedVersionIsAboveRequested(true);
        when(resolverUtil.resolveTransitiveDependenciesVerbose(anyList()))
                .thenReturn(buildTreeRequestingUtil("1.4", "1.7", "2.0"));
        manageUtil("2.0", "default-group:parent:1.0");
        MavenProject parent = mock(MavenProject.class);
        when(parent.getGroupId()).thenReturn("default-group");
        when(parent.getArtifactId()).thenReturn("parent");
        when(parent.getOriginalModel()).thenReturn(new Model());
        when(project.getParent()).thenReturn(parent);

        assertThatCode(rule::execute)
                .isInstanceOf(EnforcerRuleException.class)
                .hasMessageContaining("default-group:util:2.0:classifier. "
                        + "The managed version is above every requested version.");
    }

    @Test
    void testManagedVersionAboveEveryRequestedVersionFromImportedBom() throws Exception {
        rule.setLog(mock(EnforcerLogger.class));
        rule.setFailWhenManagedVersionIsAboveRequested(true);
        when(resolverUtil.resolveTransitiveDependenciesVerbose(anyList()))
                .thenReturn(buildTreeRequestingUtil("1.4", "1.7", "2.0"));
        manageUtil("2.0", "default-group:bom:1.0");

        assertThatCode(rule::execute).doesNotThrowAnyException();
    }

    @Test
    void testManagedVersionAboveEveryRequestedVersionExcluded() throws Exception {
        rule.setLog(mock(EnforcerLogger.class));
        rule.setFailWhenManagedVersionIsAboveRequested(true);
        rule.setExcludes(Collections.singletonList("default-group:util"));
        when(resolverUtil.resolveTransitiveDependenciesVerbose(anyList()))
                .thenReturn(buildTreeRequestingUtil("1.4", "1.7", "2.0"));
        manageUtil("2.0", "default-group:project:1.0");

        assertThatCode(rule::execute).doesNotThrowAnyException();
    }

    @Test
    void testManagedVersionAboveEveryRequestedVersionExcludedByGroupIdOnly() throws Exception {
        rule.setLog(mock(EnforcerLogger.class));
        rule.setFailWhenManagedVersionIsAboveRequested(true);
        rule.setExcludes(Collections.singletonList("default-group"));
        when(resolverUtil.resolveTransitiveDependenciesVerbose(anyList()))
                .thenReturn(buildTreeRequestingUtil("1.4", "1.7", "2.0"));
        manageUtil("2.0", "default-group:project:1.0");

        assertThatCode(rule::execute).doesNotThrowAnyException();
    }

    @Test
    void testManagedVersionInsideRequestedRange() throws Exception {
        rule.setLog(mock(EnforcerLogger.class));
        rule.setFailWhenManagedVersionIsAboveRequested(true);
        when(resolverUtil.resolveTransitiveDependenciesVerbose(anyList()))
                .thenReturn(buildTreeRequestingUtil("1.4", "[1.5,3.0)", "2.0"));
        manageUtil("2.0", "default-group:project:1.0");

        assertThatCode(rule::execute).doesNotThrowAnyException();
    }

    @Test
    void testManagedVersionAboveDirectDependency() throws Exception {
        rule.setLog(mock(EnforcerLogger.class));
        rule.setFailWhenManagedVersionIsAboveRequested(true);
        when(resolverUtil.resolveTransitiveDependenciesVerbose(anyList()))
                .thenReturn(new DependencyNodeBuilder()
                        .withType(DependencyNodeBuilder.Type.POM)
                        .withChildNode(new DependencyNodeBuilder()
                                .withArtifactId("util")
                                .withType(DependencyNodeBuilder.Type.JAR)
                                .withVersion("1.5")
                                .build())
                        .withChildNode(new DependencyNodeBuilder()
                                .withArtifactId("lib-a")
                                .withVersion("1.0")
                                .withChildNode(new DependencyNodeBuilder()
                                        .withArtifactId("util")
                                        .withType(DependencyNodeBuilder.Type.JAR)
                                        .withVersion("2.0")
                                        .withPremanagedVersion("1.4")
                                        .build())
                                .build())
                        .build());
        manageUtil("2.0", "default-group:project:1.0");
        when(project.getDependencies()).thenReturn(Collections.singletonList(buildUtil("1.5")));

        assertThatCode(rule::execute).doesNotThrowAnyException();
    }

    @Test
    void testManagedVersionAboveEveryRequestedVersionWithoutDependencyManagement() throws Exception {
        rule.setLog(mock(EnforcerLogger.class));
        rule.setFailWhenManagedVersionIsAboveRequested(true);
        when(resolverUtil.resolveTransitiveDependenciesVerbose(anyList()))
                .thenReturn(buildTreeRequestingUtil("1.4", "1.7", "2.0"));

        assertThatCode(rule::execute).doesNotThrowAnyException();
    }

    @Test
    void testManagedDependencyAbsentFromTree() throws Exception {
        rule.setLog(mock(EnforcerLogger.class));
        rule.setFailWhenManagedVersionIsAboveRequested(true);
        when(resolverUtil.resolveTransitiveDependenciesVerbose(anyList()))
                .thenReturn(new DependencyNodeBuilder()
                        .withType(DependencyNodeBuilder.Type.POM)
                        .withChildNode(new DependencyNodeBuilder()
                                .withArtifactId("lib-a")
                                .withVersion("1.0")
                                .build())
                        .build());
        manageUtil("2.0", "default-group:project:1.0");

        assertThatCode(rule::execute).doesNotThrowAnyException();
    }

    @Test
    void testManagedVersionAboveEveryRequestedVersionWithoutRecordedSource() throws Exception {
        rule.setLog(mock(EnforcerLogger.class));
        rule.setFailWhenManagedVersionIsAboveRequested(true);
        when(resolverUtil.resolveTransitiveDependenciesVerbose(anyList()))
                .thenReturn(buildTreeRequestingUtil("1.4", "1.7", "2.0"));
        manageUtil("2.0", "default-group:project:1.0");
        project.getDependencyManagement().getDependencies().get(0).setLocation("version", null);

        assertThatCode(rule::execute)
                .isInstanceOf(EnforcerRuleException.class)
                .hasMessageContaining("default-group:util:2.0:classifier. "
                        + "The managed version is above every requested version.");
    }

    @Test
    void testManagedVersionAboveEveryRequestedVersionInExcludedScope() throws Exception {
        rule.setLog(mock(EnforcerLogger.class));
        rule.setFailWhenManagedVersionIsAboveRequested(true);
        when(resolverUtil.resolveTransitiveDependenciesVerbose(anyList()))
                .thenReturn(new DependencyNodeBuilder()
                        .withType(DependencyNodeBuilder.Type.POM)
                        .withChildNode(new DependencyNodeBuilder()
                                .withArtifactId("lib-a")
                                .withVersion("1.0")
                                .withScope("test")
                                .withChildNode(new DependencyNodeBuilder()
                                        .withArtifactId("util")
                                        .withType(DependencyNodeBuilder.Type.JAR)
                                        .withVersion("2.0")
                                        .withPremanagedVersion("1.4")
                                        .withScope("test")
                                        .build())
                                .build())
                        .build());
        manageUtil("2.0", "default-group:project:1.0");

        assertThatCode(rule::execute).doesNotThrowAnyException();
    }

    @Test
    void testManagedVersionAboveEveryRequestedVersionOfOtherClassifier() throws Exception {
        rule.setLog(mock(EnforcerLogger.class));
        rule.setFailWhenManagedVersionIsAboveRequested(true);
        when(resolverUtil.resolveTransitiveDependenciesVerbose(anyList()))
                .thenReturn(new DependencyNodeBuilder()
                        .withType(DependencyNodeBuilder.Type.POM)
                        .withChildNode(new DependencyNodeBuilder()
                                .withArtifactId("lib-a")
                                .withVersion("1.0")
                                .withChildNode(new DependencyNodeBuilder()
                                        .withArtifactId("util")
                                        .withType(DependencyNodeBuilder.Type.JAR)
                                        .withClassifier("tests")
                                        .withVersion("2.0")
                                        .withPremanagedVersion("1.4")
                                        .build())
                                .build())
                        .build());
        manageUtil("2.0", "default-group:project:1.0");

        assertThatCode(rule::execute).doesNotThrowAnyException();
    }

    @Test
    void testManagedDependencyWithoutVersion() throws Exception {
        rule.setLog(mock(EnforcerLogger.class));
        rule.setFailWhenManagedVersionIsAboveRequested(true);
        when(resolverUtil.resolveTransitiveDependenciesVerbose(anyList()))
                .thenReturn(buildTreeRequestingUtil(null, null, "2.0"));
        manage(buildUtil(null));

        assertThatCode(rule::execute).doesNotThrowAnyException();
    }

    @Test
    void testManagedVersionRangeInsideRequestedRange() throws Exception {
        rule.setLog(mock(EnforcerLogger.class));
        rule.setFailWhenManagedVersionIsAboveRequested(true);
        when(resolverUtil.resolveTransitiveDependenciesVerbose(anyList()))
                .thenReturn(buildTreeRequestingUtil("1.4", "[1.5,1.9)", "1.8"));
        manageUtil("[1.5,1.9)", "default-group:project:1.0");

        assertThatCode(rule::execute).doesNotThrowAnyException();
    }

    @Test
    void testManagedTimestampedSnapshotOfRequestedSnapshot() throws Exception {
        rule.setLog(mock(EnforcerLogger.class));
        rule.setFailWhenManagedVersionIsAboveRequested(true);
        when(resolverUtil.resolveTransitiveDependenciesVerbose(anyList()))
                .thenReturn(buildTreeRequestingUtil("2.4", "2.5-SNAPSHOT", "2.5-20200101.120000-1"));
        manageUtil("2.5-20200101.120000-1", "default-group:project:1.0");

        assertThatCode(rule::execute).doesNotThrowAnyException();
    }

    @Test
    void testManagedVersionOfUninterpolatedModelId() throws Exception {
        rule.setLog(mock(EnforcerLogger.class));
        rule.setFailWhenManagedVersionIsAboveRequested(true);
        when(resolverUtil.resolveTransitiveDependenciesVerbose(anyList()))
                .thenReturn(buildTreeRequestingUtil("1.4", "1.7", "2.0"));
        manageUtil("2.0", "default-group:project:${revision}");

        assertThatCode(rule::execute)
                .isInstanceOf(EnforcerRuleException.class)
                .hasMessageContaining("default-group:util:2.0:classifier. "
                        + "The managed version is above every requested version.");
    }

    @Test
    void testManagedVersionWithLocationWithoutSource() throws Exception {
        rule.setLog(mock(EnforcerLogger.class));
        rule.setFailWhenManagedVersionIsAboveRequested(true);
        when(resolverUtil.resolveTransitiveDependenciesVerbose(anyList()))
                .thenReturn(buildTreeRequestingUtil("1.4", "1.7", "2.0"));
        Dependency util = buildUtil("2.0");
        util.setLocation("version", new InputLocation(1, 1));
        manage(util);

        assertThatCode(rule::execute)
                .isInstanceOf(EnforcerRuleException.class)
                .hasMessageContaining("default-group:util:2.0:classifier. "
                        + "The managed version is above every requested version.");
    }

    @Test
    void testManagedVersionWithSourceWithoutModelId() throws Exception {
        rule.setLog(mock(EnforcerLogger.class));
        rule.setFailWhenManagedVersionIsAboveRequested(true);
        when(resolverUtil.resolveTransitiveDependenciesVerbose(anyList()))
                .thenReturn(buildTreeRequestingUtil("1.4", "1.7", "2.0"));
        manageUtil("2.0", null);

        assertThatCode(rule::execute)
                .isInstanceOf(EnforcerRuleException.class)
                .hasMessageContaining("default-group:util:2.0:classifier. "
                        + "The managed version is above every requested version.");
    }

    @Test
    void testManagedTestJarVersionAboveRequestedVersion() throws Exception {
        rule.setLog(mock(EnforcerLogger.class));
        rule.setFailWhenManagedVersionIsAboveRequested(true);
        when(resolverUtil.resolveTransitiveDependenciesVerbose(anyList()))
                .thenReturn(new DependencyNodeBuilder()
                        .withType(DependencyNodeBuilder.Type.POM)
                        .withChildNode(new DependencyNodeBuilder()
                                .withArtifactId("lib-a")
                                .withVersion("1.0")
                                .withChildNode(new DependencyNodeBuilder()
                                        .withArtifactId("util")
                                        .withType(DependencyNodeBuilder.Type.TEST_JAR)
                                        .withClassifier("tests")
                                        .withVersion("2.0")
                                        .withPremanagedVersion("1.4")
                                        .build())
                                .build())
                        .build());
        manage(buildUtilTestJar("2.0"));

        assertThatCode(rule::execute)
                .isInstanceOf(EnforcerRuleException.class)
                .hasMessageContaining(
                        "default-group:util:2.0:tests. " + "The managed version is above every requested version.")
                .hasMessageContaining("<type>test-jar</type>")
                .hasMessageContaining("<classifier>tests</classifier>");
    }

    @Test
    void testManagedWarVersionAboveRequestedVersion() throws Exception {
        rule.setLog(mock(EnforcerLogger.class));
        rule.setFailWhenManagedVersionIsAboveRequested(true);
        when(resolverUtil.resolveTransitiveDependenciesVerbose(anyList()))
                .thenReturn(new DependencyNodeBuilder()
                        .withType(DependencyNodeBuilder.Type.POM)
                        .withChildNode(new DependencyNodeBuilder()
                                .withArtifactId("lib-a")
                                .withVersion("1.0")
                                .withChildNode(new DependencyNodeBuilder()
                                        .withArtifactId("util")
                                        .withType(DependencyNodeBuilder.Type.WAR)
                                        .withClassifier("")
                                        .withVersion("2.0")
                                        .withPremanagedVersion("1.4")
                                        .build())
                                .build())
                        .build());
        Dependency util = buildUtil("2.0");
        util.setType("war");
        util.setClassifier(null);
        manage(util);

        assertThatCode(rule::execute)
                .isInstanceOf(EnforcerRuleException.class)
                .hasMessageContaining("<type>war</type>")
                .hasMessageNotContaining("<classifier>");
    }

    @Test
    void testManagedTestJarDoesNotManageOtherTypes() throws Exception {
        rule.setLog(mock(EnforcerLogger.class));
        rule.setFailWhenManagedVersionIsAboveRequested(true);
        when(resolverUtil.resolveTransitiveDependenciesVerbose(anyList()))
                .thenReturn(buildTreeRequestingUtil("1.4", "1.7", "2.0"));
        manage(buildUtilTestJar("2.0"));

        assertThatCode(rule::execute).doesNotThrowAnyException();
    }

    @Test
    void testDirectDependencyAbsentFromTree() throws Exception {
        rule.setLog(mock(EnforcerLogger.class));
        rule.setFailWhenManagedVersionIsAboveRequested(true);
        when(resolverUtil.resolveTransitiveDependenciesVerbose(anyList()))
                .thenReturn(buildTreeRequestingUtil("1.4", "1.7", "2.0"));
        manageUtil("2.0", "default-group:project:1.0");
        when(project.getDependencies()).thenReturn(Collections.singletonList(buildUtil("2.0")));

        assertThatCode(rule::execute).doesNotThrowAnyException();
    }

    @Test
    void testManagedVersionBelowRequestedRange() throws Exception {
        rule.setLog(mock(EnforcerLogger.class));
        rule.setFailWhenManagedVersionIsAboveRequested(true);
        when(resolverUtil.resolveTransitiveDependenciesVerbose(anyList()))
                .thenReturn(buildTreeRequestingUtil("1.4", "[1.5,1.9)", "1.4"));
        manageUtil("1.4", "default-group:project:1.0");

        assertThatCode(rule::execute).doesNotThrowAnyException();
    }

    @Test
    void testManagedVersionAboveRequestedRange() throws Exception {
        rule.setLog(mock(EnforcerLogger.class));
        rule.setFailWhenManagedVersionIsAboveRequested(true);
        when(resolverUtil.resolveTransitiveDependenciesVerbose(anyList()))
                .thenReturn(buildTreeRequestingUtil("1.4", "[1.5,1.9)", "1.9"));
        manageUtil("1.9", "default-group:project:1.0");

        assertThatCode(rule::execute)
                .isInstanceOf(EnforcerRuleException.class)
                .hasMessageContaining(
                        "default-group:util:1.9:classifier. " + "The managed version is above every requested version.")
                .hasMessageNotContaining("To fix this");
    }

    @Test
    void testManagedVersionWithInvalidRequestedRange() throws Exception {
        rule.setLog(mock(EnforcerLogger.class));
        rule.setFailWhenManagedVersionIsAboveRequested(true);
        when(resolverUtil.resolveTransitiveDependenciesVerbose(anyList()))
                .thenReturn(buildTreeRequestingUtil("1.4", "[1.5", "2.0"));
        manageUtil("2.0", "default-group:project:1.0");

        assertThatCode(rule::execute).doesNotThrowAnyException();
    }

    @Test
    void testManagedVersionInsideRequestedPrefixRange() throws Exception {
        rule.setLog(mock(EnforcerLogger.class));
        rule.setFailWhenManagedVersionIsAboveRequested(true);
        when(resolverUtil.resolveTransitiveDependenciesVerbose(anyList()))
                .thenReturn(buildTreeRequestingUtil("1.4", "[1.*]", "1.8"));
        manageUtil("1.8", "default-group:project:1.0");

        assertThatCode(rule::execute).doesNotThrowAnyException();
    }

    @Test
    void testManagedVersionWithLatestRequested() throws Exception {
        rule.setLog(mock(EnforcerLogger.class));
        rule.setFailWhenManagedVersionIsAboveRequested(true);
        when(resolverUtil.resolveTransitiveDependenciesVerbose(anyList()))
                .thenReturn(buildTreeRequestingUtil("1.4", "LATEST", "2.0"));
        manageUtil("2.0", "default-group:project:1.0");

        assertThatCode(rule::execute).doesNotThrowAnyException();
    }

    @Test
    void testManagedVersionWithReleaseRequested() throws Exception {
        rule.setLog(mock(EnforcerLogger.class));
        rule.setFailWhenManagedVersionIsAboveRequested(true);
        when(resolverUtil.resolveTransitiveDependenciesVerbose(anyList()))
                .thenReturn(buildTreeRequestingUtil("1.4", "RELEASE", "2.0"));
        manageUtil("2.0", "default-group:project:1.0");

        assertThatCode(rule::execute).doesNotThrowAnyException();
    }

    @Test
    void testManagedVersionAboveRequestedRangeWithExclusiveLowerBound() throws Exception {
        rule.setLog(mock(EnforcerLogger.class));
        rule.setFailWhenManagedVersionIsAboveRequested(true);
        when(resolverUtil.resolveTransitiveDependenciesVerbose(anyList()))
                .thenReturn(buildTreeRequestingUtil("1.4", "(1.0,1.9)", "2.0"));
        manageUtil("2.0", "default-group:project:1.0");

        assertThatCode(rule::execute)
                .isInstanceOf(EnforcerRuleException.class)
                .hasMessageContaining(
                        "default-group:util:2.0:classifier. " + "The managed version is above every requested version.")
                .hasMessageNotContaining("To fix this");
    }

    @Test
    void testManagedVersionBelowRequestedRangeWithoutUpperBound() throws Exception {
        rule.setLog(mock(EnforcerLogger.class));
        rule.setFailWhenManagedVersionIsAboveRequested(true);
        when(resolverUtil.resolveTransitiveDependenciesVerbose(anyList()))
                .thenReturn(buildTreeRequestingUtil("1.4", "[1.5,)", "1.4"));
        manageUtil("1.4", "default-group:project:1.0");

        assertThatCode(rule::execute).doesNotThrowAnyException();
    }

    @Test
    void testManagedVersionEqualToInclusiveUpperBoundOfRequestedRange() throws Exception {
        rule.setLog(mock(EnforcerLogger.class));
        rule.setFailWhenManagedVersionIsAboveRequested(true);
        when(resolverUtil.resolveTransitiveDependenciesVerbose(anyList()))
                .thenReturn(buildTreeRequestingUtil("1.4", "[1.5,2.0]", "2.0"));
        manageUtil("2.0", "default-group:project:1.0");

        assertThatCode(rule::execute).doesNotThrowAnyException();
    }

    @Test
    void testManagedVersionOfUninterpolatedGroupId() throws Exception {
        rule.setLog(mock(EnforcerLogger.class));
        rule.setFailWhenManagedVersionIsAboveRequested(true);
        when(resolverUtil.resolveTransitiveDependenciesVerbose(anyList()))
                .thenReturn(buildTreeRequestingUtil("1.4", "1.7", "2.0"));
        manageUtil("2.0", "${group}:project:1.0");
        Model model = new Model();
        model.setGroupId("${group}");
        model.setArtifactId("project");
        when(project.getOriginalModel()).thenReturn(model);

        assertThatCode(rule::execute)
                .isInstanceOf(EnforcerRuleException.class)
                .hasMessageContaining("default-group:util:2.0:classifier. "
                        + "The managed version is above every requested version.");
    }

    @Test
    void testManagedVersionOfUninterpolatedInheritedGroupId() throws Exception {
        rule.setLog(mock(EnforcerLogger.class));
        rule.setFailWhenManagedVersionIsAboveRequested(true);
        when(resolverUtil.resolveTransitiveDependenciesVerbose(anyList()))
                .thenReturn(buildTreeRequestingUtil("1.4", "1.7", "2.0"));
        manageUtil("2.0", "${group}:project:1.0");
        Parent parent = new Parent();
        parent.setGroupId("${group}");
        Model model = new Model();
        model.setParent(parent);
        model.setArtifactId("project");
        when(project.getOriginalModel()).thenReturn(model);

        assertThatCode(rule::execute)
                .isInstanceOf(EnforcerRuleException.class)
                .hasMessageContaining("default-group:util:2.0:classifier. "
                        + "The managed version is above every requested version.");
    }

    private DependencyNode buildTreeRequestingUtil(
            String libAUtilVersion, String libBUtilVersion, String managedUtilVersion) {
        return new DependencyNodeBuilder()
                .withType(DependencyNodeBuilder.Type.POM)
                .withChildNode(new DependencyNodeBuilder()
                        .withArtifactId("lib-a")
                        .withVersion("1.0")
                        .withChildNode(new DependencyNodeBuilder()
                                .withArtifactId("util")
                                .withType(DependencyNodeBuilder.Type.JAR)
                                .withVersion(managedUtilVersion)
                                .withPremanagedVersion(libAUtilVersion)
                                .build())
                        .build())
                .withChildNode(new DependencyNodeBuilder()
                        .withArtifactId("lib-b")
                        .withVersion("1.0")
                        .withChildNode(new DependencyNodeBuilder()
                                .withArtifactId("util")
                                .withType(DependencyNodeBuilder.Type.JAR)
                                .withVersion(managedUtilVersion)
                                .withPremanagedVersion(libBUtilVersion)
                                .build())
                        .build())
                .build();
    }

    private void manageUtil(String version, String declaringModelId) {
        InputSource source = new InputSource();
        source.setModelId(declaringModelId);
        Dependency util = buildUtil(version);
        util.setLocation("version", new InputLocation(1, 1, source));
        manage(util);
    }

    private Dependency buildUtil(String version) {
        Dependency util = new Dependency();
        util.setGroupId("default-group");
        util.setArtifactId("util");
        util.setClassifier("classifier");
        util.setVersion(version);
        return util;
    }

    private Dependency buildUtilTestJar(String version) {
        Dependency utilTestJar = new Dependency();
        utilTestJar.setGroupId("default-group");
        utilTestJar.setArtifactId("util");
        utilTestJar.setType("test-jar");
        utilTestJar.setVersion(version);
        return utilTestJar;
    }

    private void manage(Dependency dependency) {
        when(project.getGroupId()).thenReturn("default-group");
        when(project.getArtifactId()).thenReturn("project");
        when(project.getOriginalModel()).thenReturn(new Model());
        DefaultRepositorySystemSession repositorySession = new DefaultRepositorySystemSession();
        repositorySession.setArtifactTypeRegistry(
                new DefaultArtifactTypeRegistry().add(new DefaultArtifactType("test-jar", "jar", "tests", "java")));
        when(session.getRepositorySession()).thenReturn(repositorySession);

        DependencyManagement dependencyManagement = new DependencyManagement();
        dependencyManagement.addDependency(dependency);
        when(project.getDependencyManagement()).thenReturn(dependencyManagement);
    }

    @Test
    void includesMatchByGroupIdOnly() throws Exception {
        rule.setLog(mock(EnforcerLogger.class));
        rule.setIncludes(Collections.singletonList("default-group"));

        when(resolverUtil.resolveTransitiveDependenciesVerbose(anyList())).thenReturn(conflictOnChildA());

        assertThatCode(rule::execute)
                .isInstanceOf(EnforcerRuleException.class)
                .hasMessageContaining("default-group:childA:1.0.0:classifier")
                .hasMessageContaining("default-group:childA:2.0.0:classifier");
    }

    @Test
    void includesWithOtherGroupIdSkipConflict() throws Exception {
        rule.setLog(mock(EnforcerLogger.class));
        rule.setIncludes(Collections.singletonList("other-group"));

        when(resolverUtil.resolveTransitiveDependenciesVerbose(anyList())).thenReturn(conflictOnChildA());

        assertThatCode(rule::execute).doesNotThrowAnyException();
    }

    @Test
    void excludesMatchByGroupIdOnly() throws Exception {
        rule.setLog(mock(EnforcerLogger.class));
        rule.setExcludes(Collections.singletonList("default-group"));

        when(resolverUtil.resolveTransitiveDependenciesVerbose(anyList())).thenReturn(conflictOnChildA());

        assertThatCode(rule::execute).doesNotThrowAnyException();
    }

    private static DependencyNode conflictOnChildA() {
        return new DependencyNodeBuilder()
                .withType(DependencyNodeBuilder.Type.POM)
                .withChildNode(new DependencyNodeBuilder()
                        .withArtifactId("childA")
                        .withVersion("1.0.0")
                        .build())
                .withChildNode(new DependencyNodeBuilder()
                        .withArtifactId("childA")
                        .withVersion("2.0.0")
                        .build())
                .build();
    }
}
