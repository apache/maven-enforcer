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
import org.eclipse.aether.graph.DependencyNode;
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
