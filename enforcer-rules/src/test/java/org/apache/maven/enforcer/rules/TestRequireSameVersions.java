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
package org.apache.maven.enforcer.rules;

import java.io.IOException;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;

import org.apache.maven.artifact.Artifact;
import org.apache.maven.enforcer.rule.api.EnforcerRuleException;
import org.apache.maven.enforcer.rules.utils.EnforcerArtifactStubFactory;
import org.apache.maven.execution.MavenSession;
import org.apache.maven.model.Build;
import org.apache.maven.model.Model;
import org.apache.maven.model.Plugin;
import org.apache.maven.model.PluginManagement;
import org.apache.maven.model.ReportPlugin;
import org.apache.maven.model.Reporting;
import org.apache.maven.project.MavenProject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * The Class TestRequireSameVersions.
 *
 * @author <a href="mailto:brianf@apache.org">Brian Fox</a>
 */
class TestRequireSameVersions {
    private static final EnforcerArtifactStubFactory ARTIFACT_FACTORY = new EnforcerArtifactStubFactory();

    private MavenProject project;
    private RequireSameVersions rule;

    @BeforeEach
    void setup() {
        project = mock(MavenProject.class);
        when(project.getModel()).thenReturn(new Model());
        rule = new RequireSameVersions(project, mock(MavenSession.class));
    }

    @Test
    void testProjectWithSameVersionsInBuildAndReport() throws Exception {
        String version = "1.0.0";
        Artifact dependency = constructArtifact("acme-dependency", version);
        Artifact buildPluginOne = constructArtifact("acme-build-plugin-one", version);
        Artifact buildPluginTwo = constructArtifact("acme-build-plugin-two", version);
        Artifact reportPluginOne = constructArtifact("acme-report-plugin-one", version);
        Artifact reportPluginTwo = constructArtifact("acme-report-plugin-two", version);
        rule.addDependency(extractGaString(dependency));
        rule.addBuildPlugin(extractGaString(buildPluginOne));
        rule.addBuildPlugin(extractGaString(buildPluginTwo));
        rule.addReportPlugin(extractGaString(reportPluginOne));
        rule.addReportPlugin(extractGaString(reportPluginTwo));

        HashSet<Artifact> dependencies = new HashSet<>();
        dependencies.add(dependency);
        HashSet<Artifact> pluginArtifacts = new HashSet<>();
        pluginArtifacts.add(buildPluginOne);
        pluginArtifacts.add(buildPluginTwo);
        HashSet<Artifact> reportArtifacts = new HashSet<>();
        reportArtifacts.add(reportPluginOne);
        reportArtifacts.add(reportPluginTwo);
        when(project.getArtifacts()).thenReturn(dependencies);
        when(project.getPluginArtifacts()).thenReturn(pluginArtifacts);
        when(project.getReportArtifacts()).thenReturn(reportArtifacts);

        assertThatCode(rule::execute).doesNotThrowAnyException();
    }

    @Test
    void testProjectWithSameVersionsInPlugins() throws Exception {
        String version = "1.0.0";
        Artifact dependency = constructArtifact("acme-dependency", version);
        Artifact buildPluginOne = constructArtifact("acme-build-plugin-one", version);
        Artifact buildPluginTwo = constructArtifact("acme-build-plugin-two", version);
        Artifact reportPluginOne = constructArtifact("acme-report-plugin-one", version);
        Artifact reportPluginTwo = constructArtifact("acme-report-plugin-two", version);
        rule.addDependency(extractGaString(dependency));
        rule.addPlugin(extractGaString(buildPluginOne));
        rule.addPlugin(extractGaString(buildPluginTwo));
        rule.addPlugin(extractGaString(reportPluginOne));
        rule.addPlugin(extractGaString(reportPluginTwo));

        HashSet<Artifact> dependencies = new HashSet<>();
        dependencies.add(dependency);
        HashSet<Artifact> pluginArtifacts = new HashSet<>();
        pluginArtifacts.add(buildPluginOne);
        pluginArtifacts.add(buildPluginTwo);
        HashSet<Artifact> reportArtifacts = new HashSet<>();
        reportArtifacts.add(reportPluginOne);
        reportArtifacts.add(reportPluginTwo);
        when(project.getArtifacts()).thenReturn(dependencies);
        when(project.getPluginArtifacts()).thenReturn(pluginArtifacts);
        when(project.getReportArtifacts()).thenReturn(reportArtifacts);

        assertThatCode(rule::execute).doesNotThrowAnyException();
    }

    @Test
    void testProjectWithSameVersionsInBuildAndReportAndPlugins() throws Exception {
        String version = "1.0.0";
        Artifact dependency = constructArtifact("acme-dependency", version);
        Artifact buildPluginOne = constructArtifact("acme-build-plugin-one", version);
        Artifact buildPluginTwo = constructArtifact("acme-build-plugin-two", version);
        Artifact reportPluginOne = constructArtifact("acme-report-plugin-one", version);
        Artifact reportPluginTwo = constructArtifact("acme-report-plugin-two", version);
        rule.addDependency(extractGaString(dependency));
        rule.addBuildPlugin(extractGaString(buildPluginOne));
        rule.addPlugin(extractGaString(buildPluginTwo));
        rule.addReportPlugin(extractGaString(reportPluginOne));
        rule.addPlugin(extractGaString(reportPluginTwo));

        HashSet<Artifact> dependencies = new HashSet<>();
        dependencies.add(dependency);
        HashSet<Artifact> pluginArtifacts = new HashSet<>();
        pluginArtifacts.add(buildPluginOne);
        pluginArtifacts.add(buildPluginTwo);
        HashSet<Artifact> reportArtifacts = new HashSet<>();
        reportArtifacts.add(reportPluginOne);
        reportArtifacts.add(reportPluginTwo);
        when(project.getArtifacts()).thenReturn(dependencies);
        when(project.getPluginArtifacts()).thenReturn(pluginArtifacts);
        when(project.getReportArtifacts()).thenReturn(reportArtifacts);

        assertThatCode(rule::execute).doesNotThrowAnyException();
    }

    @Test
    void testProjectWithDifferentPluginVersionsInBuildAndReport() throws Exception {
        String version = "1.0.0";
        Artifact dependency = constructArtifact("acme-dependency", version);
        Artifact buildPluginOne = constructArtifact("acme-build-plugin-one", version);
        Artifact buildPluginTwo = constructArtifact("acme-build-plugin-two", "1.0.1");
        Artifact reportPluginOne = constructArtifact("acme-report-plugin-one", version);
        Artifact reportPluginTwo = constructArtifact("acme-report-plugin-two", version);
        rule.addDependency(extractGaString(dependency));
        rule.addBuildPlugin(extractGaString(buildPluginOne));
        rule.addBuildPlugin(extractGaString(buildPluginTwo));
        rule.addReportPlugin(extractGaString(reportPluginOne));
        rule.addReportPlugin(extractGaString(reportPluginTwo));

        HashSet<Artifact> dependencies = new HashSet<>();
        dependencies.add(dependency);
        HashSet<Artifact> pluginArtifacts = new HashSet<>();
        pluginArtifacts.add(buildPluginOne);
        pluginArtifacts.add(buildPluginTwo);
        HashSet<Artifact> reportArtifacts = new HashSet<>();
        reportArtifacts.add(reportPluginOne);
        reportArtifacts.add(reportPluginTwo);
        when(project.getArtifacts()).thenReturn(dependencies);
        when(project.getPluginArtifacts()).thenReturn(pluginArtifacts);
        when(project.getReportArtifacts()).thenReturn(reportArtifacts);

        assertThatCode(rule::execute).isInstanceOf(EnforcerRuleException.class);
    }

    @Test
    void testProjectWithDifferentPluginVersionsInPlugins() throws Exception {
        String version = "1.0.0";
        Artifact dependency = constructArtifact("acme-dependency", version);
        Artifact buildPluginOne = constructArtifact("acme-build-plugin-one", version);
        Artifact buildPluginTwo = constructArtifact("acme-build-plugin-two", "1.0.1");
        Artifact reportPluginOne = constructArtifact("acme-report-plugin-one", version);
        Artifact reportPluginTwo = constructArtifact("acme-report-plugin-two", version);
        rule.addDependency(extractGaString(dependency));
        rule.addPlugin(extractGaString(buildPluginOne));
        rule.addPlugin(extractGaString(buildPluginTwo));
        rule.addPlugin(extractGaString(reportPluginOne));
        rule.addPlugin(extractGaString(reportPluginTwo));

        HashSet<Artifact> dependencies = new HashSet<>();
        dependencies.add(dependency);
        HashSet<Artifact> pluginArtifacts = new HashSet<>();
        pluginArtifacts.add(buildPluginOne);
        pluginArtifacts.add(buildPluginTwo);
        HashSet<Artifact> reportArtifacts = new HashSet<>();
        reportArtifacts.add(reportPluginOne);
        reportArtifacts.add(reportPluginTwo);
        when(project.getArtifacts()).thenReturn(dependencies);
        when(project.getPluginArtifacts()).thenReturn(pluginArtifacts);
        when(project.getReportArtifacts()).thenReturn(reportArtifacts);

        assertThatCode(rule::execute).isInstanceOf(EnforcerRuleException.class);
    }

    @Test
    void testProjectWithDifferentPluginVersionsInBuildAndReportAndPlugins() throws Exception {
        String version = "1.0.0";
        Artifact dependency = constructArtifact("acme-dependency", version);
        Artifact buildPluginOne = constructArtifact("acme-build-plugin-one", version);
        Artifact buildPluginTwo = constructArtifact("acme-build-plugin-two", "1.0.1");
        Artifact reportPluginOne = constructArtifact("acme-report-plugin-one", version);
        Artifact reportPluginTwo = constructArtifact("acme-report-plugin-two", version);
        rule.addDependency(extractGaString(dependency));
        rule.addBuildPlugin(extractGaString(buildPluginOne));
        rule.addPlugin(extractGaString(buildPluginTwo));
        rule.addReportPlugin(extractGaString(reportPluginOne));
        rule.addPlugin(extractGaString(reportPluginTwo));

        HashSet<Artifact> dependencies = new HashSet<>();
        dependencies.add(dependency);
        HashSet<Artifact> pluginArtifacts = new HashSet<>();
        pluginArtifacts.add(buildPluginOne);
        pluginArtifacts.add(buildPluginTwo);
        HashSet<Artifact> reportArtifacts = new HashSet<>();
        reportArtifacts.add(reportPluginOne);
        reportArtifacts.add(reportPluginTwo);
        when(project.getArtifacts()).thenReturn(dependencies);
        when(project.getPluginArtifacts()).thenReturn(pluginArtifacts);
        when(project.getReportArtifacts()).thenReturn(reportArtifacts);

        assertThatCode(rule::execute).isInstanceOf(EnforcerRuleException.class);
    }

    @Test
    void testProjectWithDifferentDependencyVersionsInBuildAndReportAndPlugins() throws Exception {
        String version = "1.0.0";
        Artifact dependency = constructArtifact("acme-dependency", "1.0.1");
        Artifact buildPluginOne = constructArtifact("acme-build-plugin-one", version);
        Artifact buildPluginTwo = constructArtifact("acme-build-plugin-two", version);
        Artifact reportPluginOne = constructArtifact("acme-report-plugin-one", version);
        Artifact reportPluginTwo = constructArtifact("acme-report-plugin-two", version);
        rule.addDependency(extractGaString(dependency));
        rule.addBuildPlugin(extractGaString(buildPluginOne));
        rule.addPlugin(extractGaString(buildPluginTwo));
        rule.addReportPlugin(extractGaString(reportPluginOne));
        rule.addPlugin(extractGaString(reportPluginTwo));

        HashSet<Artifact> dependencies = new HashSet<>();
        dependencies.add(dependency);
        HashSet<Artifact> pluginArtifacts = new HashSet<>();
        pluginArtifacts.add(buildPluginOne);
        pluginArtifacts.add(buildPluginTwo);
        HashSet<Artifact> reportArtifacts = new HashSet<>();
        reportArtifacts.add(reportPluginOne);
        reportArtifacts.add(reportPluginTwo);
        when(project.getArtifacts()).thenReturn(dependencies);
        when(project.getPluginArtifacts()).thenReturn(pluginArtifacts);
        when(project.getReportArtifacts()).thenReturn(reportArtifacts);

        assertThatCode(rule::execute).isInstanceOf(EnforcerRuleException.class);
    }

    @Test
    void testReportPluginUsesManagedVersionWhenArtifactVersionIsRelease() throws Exception {
        String version = "3.5.3";

        Artifact buildPlugin =
                ARTIFACT_FACTORY.createArtifact("org.apache.maven.plugins", "maven-surefire-plugin", version);
        Artifact reportPlugin =
                ARTIFACT_FACTORY.createArtifact("org.apache.maven.plugins", "maven-surefire-report-plugin", "RELEASE");

        rule.addBuildPlugin(extractGaString(buildPlugin));
        rule.addReportPlugin(extractGaString(reportPlugin));

        HashSet<Artifact> pluginArtifacts = new HashSet<>();
        pluginArtifacts.add(buildPlugin);

        HashSet<Artifact> reportArtifacts = new HashSet<>();
        reportArtifacts.add(reportPlugin);

        when(project.getArtifacts()).thenReturn(new HashSet<>());
        when(project.getPluginArtifacts()).thenReturn(pluginArtifacts);
        when(project.getReportArtifacts()).thenReturn(reportArtifacts);

        Plugin managedReportPlugin = new Plugin();
        managedReportPlugin.setGroupId("org.apache.maven.plugins");
        managedReportPlugin.setArtifactId("maven-surefire-report-plugin");
        managedReportPlugin.setVersion(version);

        Build build = new Build();
        PluginManagement pluginManagement = new PluginManagement();
        pluginManagement.setPlugins(Collections.singletonList(managedReportPlugin));
        build.setPluginManagement(pluginManagement);

        when(project.getBuild()).thenReturn(build);

        assertThatCode(rule::execute).doesNotThrowAnyException();
    }

    @Test
    void testReportPluginUsesBuildPluginVersionBeforeManagedVersion() throws Exception {
        String buildPluginVersion = "3.5.3";
        String managedVersion = "3.6.0";

        Artifact buildPlugin = ARTIFACT_FACTORY.createArtifact(
                "org.apache.maven.plugins", "maven-surefire-plugin", buildPluginVersion);
        Artifact reportPlugin =
                ARTIFACT_FACTORY.createArtifact("org.apache.maven.plugins", "maven-surefire-report-plugin", "RELEASE");

        rule.addBuildPlugin(extractGaString(buildPlugin));
        rule.addReportPlugin(extractGaString(reportPlugin));

        HashSet<Artifact> pluginArtifacts = new HashSet<>();
        pluginArtifacts.add(buildPlugin);

        HashSet<Artifact> reportArtifacts = new HashSet<>();
        reportArtifacts.add(reportPlugin);

        when(project.getArtifacts()).thenReturn(new HashSet<>());
        when(project.getPluginArtifacts()).thenReturn(pluginArtifacts);
        when(project.getReportArtifacts()).thenReturn(reportArtifacts);

        Plugin buildReportPlugin = new Plugin();
        buildReportPlugin.setGroupId("org.apache.maven.plugins");
        buildReportPlugin.setArtifactId("maven-surefire-report-plugin");
        buildReportPlugin.setVersion(buildPluginVersion);

        Plugin managedReportPlugin = new Plugin();
        managedReportPlugin.setGroupId("org.apache.maven.plugins");
        managedReportPlugin.setArtifactId("maven-surefire-report-plugin");
        managedReportPlugin.setVersion(managedVersion);

        Build build = new Build();
        build.setPlugins(Collections.singletonList(buildReportPlugin));

        PluginManagement pluginManagement = new PluginManagement();
        pluginManagement.setPlugins(Collections.singletonList(managedReportPlugin));
        build.setPluginManagement(pluginManagement);

        when(project.getBuild()).thenReturn(build);

        assertThatCode(rule::execute).doesNotThrowAnyException();
    }

    @Test
    void testReportPluginFailsWhenManagedVersionDiffersFromBuildPlugin() throws Exception {
        String buildPluginVersion = "3.5.3";
        String managedVersion = "3.6.0";

        Artifact buildPlugin = ARTIFACT_FACTORY.createArtifact(
                "org.apache.maven.plugins", "maven-surefire-plugin", buildPluginVersion);
        Artifact reportPlugin =
                ARTIFACT_FACTORY.createArtifact("org.apache.maven.plugins", "maven-surefire-report-plugin", "RELEASE");

        rule.addBuildPlugin(extractGaString(buildPlugin));
        rule.addReportPlugin(extractGaString(reportPlugin));

        HashSet<Artifact> pluginArtifacts = new HashSet<>();
        pluginArtifacts.add(buildPlugin);

        HashSet<Artifact> reportArtifacts = new HashSet<>();
        reportArtifacts.add(reportPlugin);

        when(project.getArtifacts()).thenReturn(new HashSet<>());
        when(project.getPluginArtifacts()).thenReturn(pluginArtifacts);
        when(project.getReportArtifacts()).thenReturn(reportArtifacts);

        Plugin managedReportPlugin = new Plugin();
        managedReportPlugin.setGroupId("org.apache.maven.plugins");
        managedReportPlugin.setArtifactId("maven-surefire-report-plugin");
        managedReportPlugin.setVersion(managedVersion);

        Build build = new Build();
        PluginManagement pluginManagement = new PluginManagement();
        pluginManagement.setPlugins(Collections.singletonList(managedReportPlugin));
        build.setPluginManagement(pluginManagement);

        when(project.getBuild()).thenReturn(build);

        assertThatThrownBy(rule::execute).isInstanceOf(EnforcerRuleException.class);
    }

    @Test
    void shouldOutputCustomMessageWhenVersionsDiffer() throws Exception {
        String customMessage = "Custom same versions message";
        rule.setMessage(customMessage);

        Artifact dep1 = constructArtifact("acme-dep", "1.0");
        Artifact dep2 = constructArtifact("acme-dep2", "2.0");

        HashSet<Artifact> dependencies = new HashSet<>();
        dependencies.add(dep1);
        dependencies.add(dep2);

        when(project.getArtifacts()).thenReturn(dependencies);
        when(project.getPluginArtifacts()).thenReturn(new HashSet<>());
        when(project.getReportArtifacts()).thenReturn(new HashSet<>());

        rule.addDependency("org.acme:acme-dep");
        rule.addDependency("org.acme:acme-dep2");

        assertThatThrownBy(() -> rule.execute())
                .isInstanceOf(EnforcerRuleException.class)
                .hasMessageStartingWith(customMessage);
    }

    @Test
    void failureMessageListsEachPluginUnderItsVersion() throws Exception {
        Artifact surefire = constructArtifact("acme-surefire", "2.14");
        Artifact failsafe = constructArtifact("acme-failsafe", "2.15");
        Artifact surefireReport = constructArtifact("acme-surefire-report", "2.13");

        rule.addBuildPlugin(extractGaString(surefire));
        rule.addBuildPlugin(extractGaString(failsafe));
        rule.addReportPlugin(extractGaString(surefireReport));

        when(project.getArtifacts()).thenReturn(new HashSet<>());
        when(project.getPluginArtifacts()).thenReturn(new HashSet<>(Arrays.asList(surefire, failsafe)));
        when(project.getReportArtifacts()).thenReturn(Collections.singleton(surefireReport));

        when(project.getBuild()).thenReturn(new Build());

        assertThatThrownBy(rule::execute)
                .isInstanceOf(EnforcerRuleException.class)
                .hasMessageContaining("Found entries with different versions")
                .hasMessageContaining("- org.acme:acme-surefire:jar (buildPlugin)")
                .hasMessageContaining("- org.acme:acme-failsafe:jar (buildPlugin)")
                .hasMessageContaining("- org.acme:acme-surefire-report:jar (reportPlugin)");
    }

    @Test
    void shouldListMembersFromAllSourcesSharingAConflictingVersion() throws Exception {
        String conflictVersion = "1.0";
        Artifact dependencyAtConflictVersion = constructArtifact("acme-dependency", conflictVersion);
        Artifact buildPluginAtConflictVersion = constructArtifact("acme-build-plugin", conflictVersion);
        Artifact dependencyAtOtherVersion = constructArtifact("acme-other-dependency", "2.0");

        rule.addDependency(extractGaString(dependencyAtConflictVersion));
        rule.addDependency(extractGaString(dependencyAtOtherVersion));
        rule.addBuildPlugin(extractGaString(buildPluginAtConflictVersion));

        HashSet<Artifact> dependencies = new HashSet<>();
        dependencies.add(dependencyAtConflictVersion);
        dependencies.add(dependencyAtOtherVersion);
        HashSet<Artifact> pluginArtifacts = new HashSet<>();
        pluginArtifacts.add(buildPluginAtConflictVersion);

        when(project.getArtifacts()).thenReturn(dependencies);
        when(project.getPluginArtifacts()).thenReturn(pluginArtifacts);
        when(project.getReportArtifacts()).thenReturn(new HashSet<>());

        // Both members at the shared version must be named, not just the one from
        // whichever source (dependency, build plugin, report plugin) was merged last.
        assertThatThrownBy(rule::execute)
                .isInstanceOf(EnforcerRuleException.class)
                .hasMessageContaining("org.acme:acme-dependency")
                .hasMessageContaining("org.acme:acme-build-plugin");
    }

    @Test
    void testReportPluginUsesVersionFromReportingSection() throws Exception {
        assertThatCode(() -> executeWithReportingVersion("3.5.3")).doesNotThrowAnyException();
    }

    @Test
    void testReportPluginWithDifferentVersionInReportingSectionFails() {
        assertThatThrownBy(() -> executeWithReportingVersion("3.6.0"))
                .isInstanceOf(EnforcerRuleException.class)
                .hasMessageContaining("maven-surefire-report-plugin");
    }

    private void executeWithReportingVersion(String reportingVersion) throws Exception {
        Artifact buildPlugin =
                ARTIFACT_FACTORY.createArtifact("org.apache.maven.plugins", "maven-surefire-plugin", "3.5.3");
        Artifact reportPlugin =
                ARTIFACT_FACTORY.createArtifact("org.apache.maven.plugins", "maven-surefire-report-plugin", "RELEASE");

        rule.addBuildPlugin(extractGaString(buildPlugin));
        rule.addReportPlugin(extractGaString(reportPlugin));

        when(project.getArtifacts()).thenReturn(new HashSet<>());
        when(project.getPluginArtifacts()).thenReturn(new HashSet<>(Collections.singleton(buildPlugin)));
        when(project.getReportArtifacts()).thenReturn(new HashSet<>(Collections.singleton(reportPlugin)));

        ReportPlugin reportingPlugin = new ReportPlugin();
        reportingPlugin.setGroupId("org.apache.maven.plugins");
        reportingPlugin.setArtifactId("maven-surefire-report-plugin");
        reportingPlugin.setVersion(reportingVersion);

        Reporting reporting = new Reporting();
        reporting.addPlugin(reportingPlugin);

        Model model = new Model();
        model.setReporting(reporting);
        when(project.getModel()).thenReturn(model);
        when(project.getBuild()).thenReturn(new Build());

        rule.execute();
    }

    private static Artifact constructArtifact(String artifactId, String version) throws IOException {
        return ARTIFACT_FACTORY.createArtifact("org.acme", artifactId, version);
    }

    private static String extractGaString(Artifact dependency) {
        return String.format("%s:%s", dependency.getGroupId(), dependency.getArtifactId());
    }
}
