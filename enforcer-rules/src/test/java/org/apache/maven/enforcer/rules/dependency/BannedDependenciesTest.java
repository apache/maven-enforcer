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
import java.util.HashSet;
import java.util.Set;

import org.apache.maven.artifact.Artifact;
import org.apache.maven.enforcer.rule.api.EnforcerRuleException;
import org.apache.maven.enforcer.rules.utils.DependencyNodeBuilder;
import org.apache.maven.enforcer.rules.utils.EnforcerArtifactStubFactory;
import org.apache.maven.execution.MavenSession;
import org.apache.maven.project.MavenProject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * The Class BannedDependenciesTest.
 *
 * @author <a href="mailto:brianf@apache.org">Brian Fox</a>
 */
@ExtendWith(MockitoExtension.class)
class BannedDependenciesTest {

    private static final EnforcerArtifactStubFactory ARTIFACT_STUB_FACTORY = new EnforcerArtifactStubFactory();

    @Mock
    private MavenProject project;

    @Mock
    private MavenSession session;

    @Mock
    private ResolverUtil resolverUtil;

    @InjectMocks
    private BannedDependencies rule;

    @Test
    void excludesDoNotUseTransitiveDependenciesNullSafe() throws Exception {
        when(session.getCurrentProject()).thenReturn(project);
        Set<Artifact> artifacts = ARTIFACT_STUB_FACTORY.getTypedArtifacts();
        when(project.getArtifacts()).thenReturn(artifacts);
        when(project.getDependencies()).thenReturn(ARTIFACT_STUB_FACTORY.toDependencies(artifacts));

        rule.setSearchTransitive(false);
        rule.setExcludes(Collections.singletonList("g:b:*:*:compile:*"));

        assertThatCode(rule::execute)
                .isInstanceOf(EnforcerRuleException.class)
                .hasMessageContaining("g:b:jar:1.0 <--- banned via the exclude/include list");
    }

    @Test
    void excludesDoNotUseTransitiveDependencies() throws Exception {
        when(session.getCurrentProject()).thenReturn(project);
        Set<Artifact> artifacts = ARTIFACT_STUB_FACTORY.getScopedArtifacts();
        when(project.getArtifacts()).thenReturn(artifacts);
        when(project.getDependencies()).thenReturn(ARTIFACT_STUB_FACTORY.toDependencies(artifacts));

        rule.setSearchTransitive(false);
        rule.setExcludes(Collections.singletonList("*"));

        assertThatCode(rule::execute)
                .isInstanceOf(EnforcerRuleException.class)
                .hasMessageContaining("g:runtime:jar:1.0 <--- banned via the exclude/include list")
                .hasMessageContaining("g:compile:jar:1.0 <--- banned via the exclude/include list")
                .hasMessageContaining("g:provided:jar:1.0 <--- banned via the exclude/include list")
                .hasMessageContaining("g:test:jar:1.0 <--- banned via the exclude/include list")
                .hasMessageContaining("g:system:jar:1.0 <--- banned via the exclude/include list");
    }

    @Test
    void excludesAndIncludesDoNotUseTransitiveDependencies() throws Exception {
        when(session.getCurrentProject()).thenReturn(project);
        Set<Artifact> artifacts = ARTIFACT_STUB_FACTORY.getScopedArtifacts();
        when(project.getArtifacts()).thenReturn(artifacts);
        when(project.getDependencies()).thenReturn(ARTIFACT_STUB_FACTORY.toDependencies(artifacts));

        rule.setSearchTransitive(false);
        rule.setExcludes(Collections.singletonList("*"));
        rule.setIncludes(Collections.singletonList("g:compile"));

        assertThatCode(rule::execute)
                .isInstanceOf(EnforcerRuleException.class)
                .hasMessageContaining("g:runtime:jar:1.0 <--- banned via the exclude/include list")
                .hasMessageContaining("g:provided:jar:1.0 <--- banned via the exclude/include list")
                .hasMessageContaining("g:test:jar:1.0 <--- banned via the exclude/include list")
                .hasMessageContaining("g:system:jar:1.0 <--- banned via the exclude/include list")
                .hasMessageNotContaining("g:compile:jar:1.0");
    }

    @Test
    void excludesUseTransitiveDependencies() throws Exception {

        when(resolverUtil.resolveTransitiveDependencies(anyBoolean(), anyBoolean(), anyBoolean(), anyList()))
                .thenReturn(new DependencyNodeBuilder()
                        .withType(DependencyNodeBuilder.Type.POM)
                        .withChildNode(new DependencyNodeBuilder()
                                .withArtifactId("childA")
                                .withVersion("1.0.0")
                                .withChildNode(new DependencyNodeBuilder()
                                        .withType(DependencyNodeBuilder.Type.WAR)
                                        .withArtifactId("childAA")
                                        .withVersion("1.0.0-SNAPSHOT")
                                        .build())
                                .withChildNode(new DependencyNodeBuilder()
                                        .withType(DependencyNodeBuilder.Type.WAR)
                                        .withArtifactId("childAB")
                                        .withVersion("1.0.0-SNAPSHOT")
                                        .build())
                                .build())
                        .build());

        rule.setSearchTransitive(true);
        rule.setExcludes(Collections.singletonList("*:*:*:war"));

        assertThatCode(rule::execute)
                .isInstanceOf(EnforcerRuleException.class)
                .hasMessageContaining(
                        "default-group:childAA:war:classifier:1.0.0-SNAPSHOT <--- banned via the exclude/include list")
                .hasMessageContaining(
                        "default-group:childAB:war:classifier:1.0.0-SNAPSHOT <--- banned via the exclude/include list");
    }

    @Test
    void excludesAndIncludesUseTransitiveDependencies() throws Exception {

        when(resolverUtil.resolveTransitiveDependencies(anyBoolean(), anyBoolean(), anyBoolean(), anyList()))
                .thenReturn(new DependencyNodeBuilder()
                        .withType(DependencyNodeBuilder.Type.POM)
                        .withChildNode(new DependencyNodeBuilder()
                                .withArtifactId("childA")
                                .withVersion("1.0.0")
                                .withChildNode(new DependencyNodeBuilder()
                                        .withType(DependencyNodeBuilder.Type.WAR)
                                        .withArtifactId("childAA")
                                        .withVersion("1.0.0-SNAPSHOT")
                                        .build())
                                .withChildNode(new DependencyNodeBuilder()
                                        .withType(DependencyNodeBuilder.Type.WAR)
                                        .withArtifactId("childAB")
                                        .withVersion("1.0.0-SNAPSHOT")
                                        .build())
                                .build())
                        .build());

        rule.setSearchTransitive(true);
        rule.setExcludes(Collections.singletonList("*:*:*:war"));
        rule.setIncludes(Collections.singletonList("*:childAB:*:war"));

        assertThatCode(rule::execute)
                .isInstanceOf(EnforcerRuleException.class)
                .hasMessageContaining(
                        "default-group:childAA:war:classifier:1.0.0-SNAPSHOT <--- banned via the exclude/include list")
                .hasMessageNotContaining("childAB");
    }

    @Test
    void excludesReportsRootAndTransitiveDependencies() throws Exception {

        when(resolverUtil.resolveTransitiveDependencies(anyBoolean(), anyBoolean(), anyBoolean(), anyList()))
                .thenReturn(new DependencyNodeBuilder()
                        .withType(DependencyNodeBuilder.Type.POM)
                        .withChildNode(new DependencyNodeBuilder()
                                .withArtifactId("childA")
                                .withVersion("1.0.0")
                                .withChildNode(new DependencyNodeBuilder()
                                        .withType(DependencyNodeBuilder.Type.WAR)
                                        .withArtifactId("childAA")
                                        .withVersion("1.0.0-SNAPSHOT")
                                        .withChildNode(new DependencyNodeBuilder()
                                                .withType(DependencyNodeBuilder.Type.WAR)
                                                .withArtifactId("childAAA")
                                                .withVersion("1.0.0-SNAPSHOT")
                                                .build())
                                        .build())
                                .build())
                        .build());

        rule.setSearchTransitive(true);
        rule.setExcludes(Collections.singletonList("*:*:*:war"));

        assertThatCode(rule::execute)
                .isInstanceOf(EnforcerRuleException.class)
                .hasMessageContaining(
                        "default-group:childAA:war:classifier:1.0.0-SNAPSHOT <--- banned via the exclude/include list")
                .hasMessageContaining(
                        "default-group:childAAA:war:classifier:1.0.0-SNAPSHOT <--- banned via the exclude/include list");
    }

    @Test
    void optionalDependencyIsCheckedByDefaultDoNotUseTransitiveDependencies() throws Exception {
        when(session.getCurrentProject()).thenReturn(project);
        Set<Artifact> artifacts = getArtifactsWithOptional();
        when(project.getArtifacts()).thenReturn(artifacts);
        when(project.getDependencies()).thenReturn(ARTIFACT_STUB_FACTORY.toDependencies(artifacts));

        rule.setSearchTransitive(false);
        rule.setExcludes(Collections.singletonList("g:optional"));

        assertThatCode(rule::execute)
                .isInstanceOf(EnforcerRuleException.class)
                .hasMessageContaining("g:optional:jar:1.0 <--- banned via the exclude/include list");
    }

    @Test
    void ignoreOptionalsDoNotUseTransitiveDependencies() throws Exception {
        when(session.getCurrentProject()).thenReturn(project);
        Set<Artifact> artifacts = getArtifactsWithOptional();
        when(project.getArtifacts()).thenReturn(artifacts);
        when(project.getDependencies()).thenReturn(ARTIFACT_STUB_FACTORY.toDependencies(artifacts));

        rule.setSearchTransitive(false);
        rule.setIgnoreOptionals(true);
        rule.setExcludes(Collections.singletonList("g:optional"));

        assertThatCode(rule::execute).doesNotThrowAnyException();
    }

    @Test
    void ignoreOptionalsStillChecksNonOptionalDoNotUseTransitiveDependencies() throws Exception {
        when(session.getCurrentProject()).thenReturn(project);
        Set<Artifact> artifacts = getArtifactsWithOptional();
        when(project.getArtifacts()).thenReturn(artifacts);
        when(project.getDependencies()).thenReturn(ARTIFACT_STUB_FACTORY.toDependencies(artifacts));

        rule.setSearchTransitive(false);
        rule.setIgnoreOptionals(true);
        rule.setExcludes(Collections.singletonList("g"));

        assertThatCode(rule::execute)
                .isInstanceOf(EnforcerRuleException.class)
                .hasMessageContaining("g:compile:jar:1.0 <--- banned via the exclude/include list")
                .hasMessageNotContaining("g:optional");
    }

    @Test
    void optionalDependenciesAreResolvedByDefaultUseTransitiveDependencies() throws Exception {
        when(resolverUtil.resolveTransitiveDependencies(anyBoolean(), anyBoolean(), anyBoolean(), anyList()))
                .thenReturn(new DependencyNodeBuilder().build());

        rule.setSearchTransitive(true);

        assertThatCode(rule::execute).doesNotThrowAnyException();

        verify(resolverUtil).resolveTransitiveDependencies(anyBoolean(), anyBoolean(), eq(false), anyList());
    }

    @Test
    void ignoreOptionalsUseTransitiveDependencies() throws Exception {
        when(resolverUtil.resolveTransitiveDependencies(anyBoolean(), anyBoolean(), anyBoolean(), anyList()))
                .thenReturn(new DependencyNodeBuilder().build());

        rule.setSearchTransitive(true);
        rule.setIgnoreOptionals(true);

        assertThatCode(rule::execute).doesNotThrowAnyException();

        verify(resolverUtil).resolveTransitiveDependencies(anyBoolean(), anyBoolean(), eq(true), anyList());
    }

    private static Set<Artifact> getArtifactsWithOptional() {
        Artifact optional = ARTIFACT_STUB_FACTORY.createArtifact("g", "optional", "1.0");
        optional.setOptional(true);
        Set<Artifact> artifacts = new HashSet<>();
        artifacts.add(ARTIFACT_STUB_FACTORY.createArtifact("g", "compile", "1.0"));
        artifacts.add(optional);
        return artifacts;
    }

    @Test
    void invalidExcludeFormat() throws Exception {
        rule.setSearchTransitive(false);
        rule.setExcludes(Collections.singletonList("::::::::::"));

        assertThatCode(rule::execute).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void invalidIncludeFormat() throws Exception {
        rule.setSearchTransitive(false);
        rule.setExcludes(Collections.singletonList("*"));
        rule.setIncludes(Collections.singletonList("*:*:x:x:x:x:x:x:x:x:"));

        assertThatCode(rule::execute).isInstanceOf(IllegalArgumentException.class);
    }
}
