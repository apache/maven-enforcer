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

import javax.inject.Inject;
import javax.inject.Named;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Predicate;
import java.util.stream.Collectors;

import org.apache.maven.RepositoryUtils;
import org.apache.maven.artifact.Artifact;
import org.apache.maven.artifact.versioning.ArtifactVersion;
import org.apache.maven.artifact.versioning.DefaultArtifactVersion;
import org.apache.maven.artifact.versioning.OverConstrainedVersionException;
import org.apache.maven.enforcer.rule.api.EnforcerRuleException;
import org.apache.maven.enforcer.rules.AbstractStandardEnforcerRule;
import org.apache.maven.enforcer.rules.utils.ArtifactUtils;
import org.apache.maven.enforcer.rules.utils.ParentNodeProvider;
import org.apache.maven.enforcer.rules.utils.ParentsVisitor;
import org.apache.maven.execution.MavenSession;
import org.apache.maven.model.DependencyManagement;
import org.apache.maven.model.InputLocation;
import org.apache.maven.model.InputSource;
import org.apache.maven.model.Model;
import org.apache.maven.project.MavenProject;
import org.eclipse.aether.artifact.ArtifactTypeRegistry;
import org.eclipse.aether.graph.Dependency;
import org.eclipse.aether.graph.DependencyNode;
import org.eclipse.aether.graph.DependencyVisitor;
import org.eclipse.aether.util.artifact.ArtifactIdUtils;
import org.eclipse.aether.util.graph.manager.DependencyManagerUtils;
import org.eclipse.aether.util.version.GenericVersionScheme;
import org.eclipse.aether.version.InvalidVersionSpecificationException;
import org.eclipse.aether.version.Version;
import org.eclipse.aether.version.VersionConstraint;
import org.eclipse.aether.version.VersionRange;
import org.eclipse.aether.version.VersionScheme;

import static org.apache.maven.artifact.Artifact.SCOPE_PROVIDED;
import static org.apache.maven.artifact.Artifact.SCOPE_TEST;

/**
 * Rule to enforce that the resolved dependency is the most recent one of all transitive dependencies.
 *
 * @author Geoffrey De Smet
 * @since 1.1
 */
@Named("requireUpperBoundDeps")
public final class RequireUpperBoundDeps extends AbstractStandardEnforcerRule {

    /**
     * @since 1.3
     */
    private boolean uniqueVersions;

    /**
     * Dependencies to ignore.
     *
     * @since TBD
     */
    private List<String> excludes = null;

    /**
     * Dependencies to include.
     *
     * @since 3.0.0
     */
    private List<String> includes = null;

    /**
     * Scopes to exclude.
     */
    private List<String> excludedScopes = Arrays.asList(SCOPE_TEST, SCOPE_PROVIDED);

    /**
     * Fail when a version set in the project's own {@code dependencyManagement} (or its parents') is above every
     * version requested in the dependency tree. Versions managed by an imported BOM and dependencies declared
     * directly by the project are not checked.
     *
     * @since 3.8.1
     */
    private boolean failWhenManagedVersionIsAboveRequested;

    private RequireUpperBoundDepsVisitor upperBoundDepsVisitor;

    private final ResolverUtil resolverUtil;

    private final MavenProject project;

    private final MavenSession session;

    @Inject
    public RequireUpperBoundDeps(ResolverUtil resolverUtil, MavenProject project, MavenSession session) {
        this.resolverUtil = Objects.requireNonNull(resolverUtil);
        this.project = Objects.requireNonNull(project);
        this.session = Objects.requireNonNull(session);
    }

    /**
     * Sets dependencies to exclude.
     * @param excludes a list of {@code groupId[:artifactId]} patterns
     */
    public void setExcludes(List<String> excludes) {
        this.excludes = excludes;
    }

    /**
     * Sets dependencies to include.
     *
     * @param includes a list of {@code groupId[:artifactId]} patterns
     */
    public void setIncludes(List<String> includes) {
        this.includes = includes;
    }

    /**
     * Sets whether to fail when a version managed by the project is above every requested version.
     *
     * @param failWhenManagedVersionIsAboveRequested {@code true} to fail in that case
     */
    public void setFailWhenManagedVersionIsAboveRequested(boolean failWhenManagedVersionIsAboveRequested) {
        this.failWhenManagedVersionIsAboveRequested = failWhenManagedVersionIsAboveRequested;
    }

    @Override
    public void execute() throws EnforcerRuleException {
        // Test-scope paths can still win mediation for a dependency also used by an included path.
        List<String> scopesExcludedDuringResolution =
                excludedScopes == null ? new ArrayList<>() : new ArrayList<>(excludedScopes);
        scopesExcludedDuringResolution.removeAll(Collections.singleton(SCOPE_TEST));
        DependencyNode node = resolverUtil.resolveTransitiveDependenciesVerbose(scopesExcludedDuringResolution);
        upperBoundDepsVisitor = new RequireUpperBoundDepsVisitor()
                .setUniqueVersions(uniqueVersions)
                .setExcludedScopes(excludedScopes)
                .setIncludes(includes);
        getLog().debug(() -> resolverUtil.dumpTree(node));
        node.accept(upperBoundDepsVisitor);
        List<String> errorMessages = buildErrorMessages(upperBoundDepsVisitor.getConflicts(), Diagnosis.CONFLICT);
        if (failWhenManagedVersionIsAboveRequested) {
            errorMessages.addAll(buildErrorMessages(
                    upperBoundDepsVisitor.getManagedAboveRequestedConflicts(collectCheckedManagedIds()),
                    Diagnosis.MANAGED_VERSION_ABOVE_REQUESTED));
        }
        if (!errorMessages.isEmpty()) {
            throw new EnforcerRuleException(
                    "Failed while enforcing RequireUpperBoundDeps. The error(s) are " + errorMessages);
        }
    }

    private List<String> buildErrorMessages(List<List<DependencyNode>> conflicts, Diagnosis diagnosis) {
        Predicate<Artifact> shouldExclude = ArtifactUtils.prepareDependencyArtifactMatcher(excludes);
        List<String> errorMessages = new ArrayList<>(conflicts.size());
        for (List<DependencyNode> conflict : conflicts) {
            Artifact artifact = ArtifactUtils.toArtifact(conflict.get(0));
            String groupArt = artifact.getGroupId() + ":" + artifact.getArtifactId();
            if (shouldExclude.test(artifact)) {
                getLog().info("Ignoring requireUpperBoundDeps in " + groupArt);
            } else {
                errorMessages.add(buildErrorMessage(conflict, diagnosis));
            }
        }
        return errorMessages;
    }

    /**
     * Collects the versionless ids of the dependencies whose version is managed by the project or its parents,
     * except those the project declares directly.
     */
    private Set<String> collectCheckedManagedIds() {
        DependencyManagement dependencyManagement = project.getDependencyManagement();
        if (dependencyManagement == null) {
            return Collections.emptySet();
        }

        Set<String> directDependencyKeys = project.getDependencies().stream()
                .map(dependency -> dependency.getGroupId() + ":" + dependency.getArtifactId())
                .collect(Collectors.toSet());
        Set<String> lineageKeys = collectLineageKeys();
        ArtifactTypeRegistry artifactTypeRegistry =
                session.getRepositorySession().getArtifactTypeRegistry();

        return dependencyManagement.getDependencies().stream()
                .filter(dependency -> dependency.getVersion() != null)
                .filter(dependency ->
                        !directDependencyKeys.contains(dependency.getGroupId() + ":" + dependency.getArtifactId()))
                .filter(dependency -> isVersionDeclaredIn(dependency, lineageKeys))
                .map(dependency -> RepositoryUtils.toDependency(dependency, artifactTypeRegistry))
                .map(dependency -> ArtifactIdUtils.toVersionlessId(dependency.getArtifact()))
                .collect(Collectors.toSet());
    }

    /**
     * Collects the {@code groupId:artifactId} of the project and its parents, both interpolated and as written in
     * their poms.
     */
    private Set<String> collectLineageKeys() {
        Set<String> lineageKeys = new HashSet<>();
        for (MavenProject lineageProject = project;
                lineageProject != null;
                lineageProject = lineageProject.getParent()) {
            lineageKeys.add(lineageProject.getGroupId() + ":" + lineageProject.getArtifactId());
            lineageKeys.add(buildRawKey(lineageProject.getOriginalModel()));
        }
        return lineageKeys;
    }

    private String buildRawKey(Model model) {
        String groupId = model.getGroupId();
        if (groupId == null && model.getParent() != null) {
            groupId = model.getParent().getGroupId();
        }
        return groupId + ":" + model.getArtifactId();
    }

    private boolean isVersionDeclaredIn(org.apache.maven.model.Dependency dependency, Set<String> lineageKeys) {
        // The version of the model id is ignored: Maven records it uninterpolated, e.g. ${revision}.
        return Optional.ofNullable(dependency.getLocation("version"))
                .map(InputLocation::getSource)
                .map(InputSource::getModelId)
                .map(modelId -> lineageKeys.stream().anyMatch(lineageKey -> modelId.startsWith(lineageKey + ":")))
                .orElse(true);
    }

    private String buildErrorMessage(List<DependencyNode> conflict, Diagnosis diagnosis) {
        StringBuilder errorMessage = new StringBuilder();
        errorMessage
                .append(System.lineSeparator())
                .append("Require upper bound dependencies error for ")
                .append(getFullArtifactName(conflict.get(0), false))
                .append(diagnosis.description)
                .append(". Paths to dependency are:")
                .append(System.lineSeparator());

        if (!conflict.isEmpty()) {
            errorMessage.append(buildTreeString(conflict.get(0)));
        }
        for (DependencyNode node : conflict.subList(1, conflict.size())) {
            errorMessage.append("and").append(System.lineSeparator());
            errorMessage.append(buildTreeString(node));
        }

        appendDependencyManagementSuggestion(errorMessage, conflict, diagnosis);

        return errorMessage.toString();
    }

    private void appendDependencyManagementSuggestion(
            StringBuilder errorMessage, List<DependencyNode> conflict, Diagnosis diagnosis) {

        if (conflict == null || conflict.isEmpty()) {
            return;
        }
        // The highest requested version may be outside a requested range.
        if (diagnosis == Diagnosis.MANAGED_VERSION_ABOVE_REQUESTED
                && conflict.stream().anyMatch(this::requestsRange)) {
            return;
        }

        org.eclipse.aether.artifact.Artifact artifact = conflict.get(0).getArtifact();
        ArtifactVersion highestVersion = null;

        for (DependencyNode node : conflict) {
            String versionStr = DependencyManagerUtils.getPremanagedVersion(node);
            if (versionStr == null) {
                org.eclipse.aether.artifact.Artifact nodeArtifact = node.getArtifact();
                versionStr = uniqueVersions ? nodeArtifact.getVersion() : nodeArtifact.getBaseVersion();
            }

            ArtifactVersion version = new DefaultArtifactVersion(versionStr);
            if (highestVersion == null || version.compareTo(highestVersion) > 0) {
                highestVersion = version;
            }
        }

        if (highestVersion == null) {
            return;
        }

        errorMessage
                .append(System.lineSeparator())
                .append("To fix this, ")
                .append(diagnosis.remedy)
                .append(" your <dependencyManagement> section:")
                .append(System.lineSeparator())
                .append("<dependencyManagement>")
                .append(System.lineSeparator())
                .append("  <dependencies>")
                .append(System.lineSeparator())
                .append("    <dependency>")
                .append(System.lineSeparator())
                .append("      <groupId>")
                .append(artifact.getGroupId())
                .append("</groupId>")
                .append(System.lineSeparator())
                .append("      <artifactId>")
                .append(artifact.getArtifactId())
                .append("</artifactId>")
                .append(System.lineSeparator())
                .append("      <version>")
                .append(highestVersion)
                .append("</version>")
                .append(System.lineSeparator());

        String type = ArtifactUtils.toArtifact(conflict.get(0)).getType();
        if (!"jar".equals(type)) {
            errorMessage.append("      <type>").append(type).append("</type>").append(System.lineSeparator());
        }

        String classifier = artifact.getClassifier();
        if (classifier != null && !classifier.isEmpty()) {
            errorMessage
                    .append("      <classifier>")
                    .append(classifier)
                    .append("</classifier>")
                    .append(System.lineSeparator());
        }

        errorMessage
                .append("    </dependency>")
                .append(System.lineSeparator())
                .append("  </dependencies>")
                .append(System.lineSeparator())
                .append("</dependencyManagement>")
                .append(System.lineSeparator());
    }

    private boolean requestsRange(DependencyNode node) {
        return Optional.ofNullable(DependencyManagerUtils.getPremanagedVersion(node))
                .flatMap(RequireUpperBoundDeps::parseVersionConstraint)
                .map(VersionConstraint::getRange)
                .isPresent();
    }

    /**
     * Parses a version or a range the way the resolver does.
     *
     * @return the constraint, or empty when the version is malformed
     */
    private static Optional<VersionConstraint> parseVersionConstraint(String version) {
        // Typed as the interface: the return type of GenericVersionScheme differs between resolver versions.
        VersionScheme versionScheme = new GenericVersionScheme();
        try {
            return Optional.of(versionScheme.parseVersionConstraint(version));
        } catch (InvalidVersionSpecificationException e) {
            return Optional.empty();
        }
    }

    private StringBuilder buildTreeString(DependencyNode node) {
        List<String> loc = new ArrayList<>();
        DependencyNode currentNode = node;
        while (currentNode != null) {
            StringBuilder line = new StringBuilder(getFullArtifactName(currentNode, false));

            if (DependencyManagerUtils.getPremanagedVersion(currentNode) != null) {
                line.append(" (version managed from ");
                line.append(DependencyManagerUtils.getPremanagedVersion(currentNode));
                line.append(")");
            }

            loc.add(line.toString());
            currentNode = upperBoundDepsVisitor.getParent(currentNode);
        }
        Collections.reverse(loc);
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < loc.size(); i++) {
            for (int j = 0; j < i; j++) {
                builder.append("  ");
            }
            builder.append("+-").append(loc.get(i));
            builder.append(System.lineSeparator());
        }
        return builder;
    }

    private String getFullArtifactName(DependencyNode node, boolean usePremanaged) {
        Artifact artifact = ArtifactUtils.toArtifact(node);

        String version = DependencyManagerUtils.getPremanagedVersion(node);
        if (!usePremanaged || version == null) {
            version = uniqueVersions ? artifact.getVersion() : artifact.getBaseVersion();
        }
        String result = artifact.getGroupId() + ":" + artifact.getArtifactId() + ":" + version;

        String classifier = artifact.getClassifier();
        if (classifier != null && !classifier.isEmpty()) {
            result += ":" + classifier;
        }

        String scope = artifact.getScope();
        if (scope != null && !"compile".equals(scope)) {
            result += " [" + scope + ']';
        }

        return result;
    }

    private enum Diagnosis {
        CONFLICT("", "add the following to"),
        MANAGED_VERSION_ABOVE_REQUESTED(
                ". The managed version is above every requested version",
                "lower the managed version, or override it if it is inherited, in");

        private final String description;
        private final String remedy;

        Diagnosis(String description, String remedy) {
            this.description = description;
            this.remedy = remedy;
        }
    }

    private static class RequireUpperBoundDepsVisitor implements DependencyVisitor, ParentNodeProvider {

        private final ParentsVisitor parentsVisitor = new ParentsVisitor();
        private boolean uniqueVersions;
        private List<String> excludedScopes = Collections.emptyList();
        private Predicate<Artifact> shouldInclude = null;

        public RequireUpperBoundDepsVisitor setUniqueVersions(boolean uniqueVersions) {
            this.uniqueVersions = uniqueVersions;
            return this;
        }

        public RequireUpperBoundDepsVisitor setExcludedScopes(List<String> excludedScopes) {
            this.excludedScopes = excludedScopes != null ? excludedScopes : Collections.emptyList();
            return this;
        }

        public RequireUpperBoundDepsVisitor setIncludes(List<String> includes) {
            this.shouldInclude = includes == null || includes.isEmpty()
                    ? null
                    : ArtifactUtils.prepareDependencyArtifactMatcher(includes);
            return this;
        }

        private final Map<String, List<DependencyNodeHopCountPair>> keyToPairsMap = new HashMap<>();

        @Override
        public boolean visitEnter(DependencyNode node) {
            parentsVisitor.visitEnter(node);
            DependencyNodeHopCountPair pair = new DependencyNodeHopCountPair(node, this);
            String key = pair.constructKey();

            if (shouldInclude != null && !shouldInclude.test(ArtifactUtils.toArtifact(node))) {
                return true;
            }

            keyToPairsMap.computeIfAbsent(key, k1 -> new ArrayList<>()).add(pair);
            keyToPairsMap.get(key).sort(DependencyNodeHopCountPair::compareTo);
            return true;
        }

        @Override
        public boolean visitLeave(DependencyNode node) {
            return parentsVisitor.visitLeave(node);
        }

        public List<List<DependencyNode>> getConflicts() {
            List<List<DependencyNode>> output = new ArrayList<>();
            for (List<DependencyNodeHopCountPair> pairs : keyToPairsMap.values()) {
                if (containsNonExcludedScope(pairs) && containsConflicts(pairs)) {
                    List<DependencyNode> outputSubList = new ArrayList<>(pairs.size());
                    for (DependencyNodeHopCountPair pair : pairs) {
                        outputSubList.add(pair.getNode());
                    }
                    output.add(outputSubList);
                }
            }
            return output;
        }

        /**
         * Finds the dependencies managed to a version above every version requested for them.
         *
         * @param managedIds the versionless ids of the dependencies to check
         * @return the nodes of each of these dependencies
         */
        List<List<DependencyNode>> getManagedAboveRequestedConflicts(Set<String> managedIds) {
            Map<String, List<DependencyNodeHopCountPair>> pairsByVersionlessId = keyToPairsMap.values().stream()
                    .flatMap(List::stream)
                    .collect(Collectors.groupingBy(
                            pair -> ArtifactIdUtils.toVersionlessId(
                                    pair.getNode().getArtifact()),
                            TreeMap::new,
                            Collectors.toList()));
            pairsByVersionlessId.keySet().retainAll(managedIds);

            return pairsByVersionlessId.values().stream()
                    .filter(this::containsNonExcludedScope)
                    .filter(this::isManagedAboveRequestedVersions)
                    .map(pairs -> pairs.stream()
                            .map(DependencyNodeHopCountPair::getNode)
                            .collect(Collectors.toList()))
                    .collect(Collectors.toList());
        }

        private boolean isManagedAboveRequestedVersions(List<DependencyNodeHopCountPair> pairs) {
            return pairs.stream()
                    .filter(pair -> DependencyManagerUtils.getPremanagedVersion(pair.getNode()) != null)
                    .findFirst()
                    .map(pair ->
                            pair.extractArtifactVersion(uniqueVersions, false).toString())
                    .flatMap(RequireUpperBoundDeps::parseVersionConstraint)
                    .map(VersionConstraint::getVersion)
                    .filter(managedVersion ->
                            pairs.stream().allMatch(pair -> pair.requestsBelow(managedVersion, uniqueVersions)))
                    .isPresent();
        }

        private boolean containsNonExcludedScope(List<DependencyNodeHopCountPair> pairs) {
            return pairs.stream().anyMatch(pair -> {
                Dependency dependency = pair.getNode().getDependency();
                return dependency == null || !excludedScopes.contains(dependency.getScope());
            });
        }

        private boolean containsConflicts(List<DependencyNodeHopCountPair> pairs) {
            DependencyNodeHopCountPair resolvedPair = pairs.get(0);
            ArtifactVersion resolvedVersion = resolvedPair.extractArtifactVersion(uniqueVersions, false);

            for (DependencyNodeHopCountPair pair : pairs) {
                ArtifactVersion version = pair.extractArtifactVersion(uniqueVersions, true);
                if (resolvedVersion.compareTo(version) < 0) {
                    return true;
                }
            }
            return false;
        }

        @Override
        public DependencyNode getParent(DependencyNode node) {
            return parentsVisitor.getParent(node);
        }
    }

    private static final class DependencyNodeHopCountPair implements Comparable<DependencyNodeHopCountPair> {
        private final DependencyNode node;
        private int hopCount;
        private final ParentNodeProvider parentNodeProvider;

        private DependencyNodeHopCountPair(DependencyNode node, ParentNodeProvider parentNodeProvider) {
            this.parentNodeProvider = parentNodeProvider;
            this.node = node;
            countHops();
        }

        private void countHops() {
            hopCount = 0;
            DependencyNode parent = parentNodeProvider.getParent(node);
            while (parent != null) {
                hopCount++;
                parent = parentNodeProvider.getParent(parent);
            }
        }

        private String constructKey() {
            Artifact artifact = ArtifactUtils.toArtifact(node);
            return artifact.getGroupId() + ":" + artifact.getArtifactId();
        }

        public DependencyNode getNode() {
            return node;
        }

        private ArtifactVersion extractArtifactVersion(boolean uniqueVersions, boolean usePremanagedVersion) {
            if (usePremanagedVersion && DependencyManagerUtils.getPremanagedVersion(node) != null) {
                return new DefaultArtifactVersion(DependencyManagerUtils.getPremanagedVersion(node));
            }

            Artifact artifact = ArtifactUtils.toArtifact(node);
            String version = uniqueVersions ? artifact.getVersion() : artifact.getBaseVersion();
            if (version != null) {
                return new DefaultArtifactVersion(version);
            }
            try {
                return artifact.getSelectedVersion();
            } catch (OverConstrainedVersionException e) {
                throw new RuntimeException("Version ranges problem with " + node.getArtifact(), e);
            }
        }

        /**
         * Tells whether every version this node accepts is below the managed one. A malformed or a dynamic version
         * ({@code LATEST}, {@code RELEASE}) is never below.
         */
        private boolean requestsBelow(Version managedVersion, boolean uniqueVersions) {
            String requestedVersion =
                    extractArtifactVersion(uniqueVersions, true).toString();
            if (Artifact.LATEST_VERSION.equals(requestedVersion) || Artifact.RELEASE_VERSION.equals(requestedVersion)) {
                return false;
            }

            return parseVersionConstraint(requestedVersion)
                    .filter(constraint -> isBelow(constraint, managedVersion))
                    .isPresent();
        }

        private boolean isBelow(VersionConstraint constraint, Version managedVersion) {
            VersionRange range = constraint.getRange();
            if (range == null) {
                return constraint.getVersion().compareTo(managedVersion) < 0;
            }

            VersionRange.Bound upperBound = range.getUpperBound();
            return upperBound != null
                    && upperBound.getVersion().compareTo(managedVersion) <= 0
                    && !range.containsVersion(managedVersion);
        }

        public int getHopCount() {
            return hopCount;
        }

        @Override
        public int compareTo(DependencyNodeHopCountPair other) {
            return Integer.compare(hopCount, other.getHopCount());
        }
    }
}
