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
package org.apache.maven.enforcer.rules.modules;

import javax.inject.Inject;
import javax.inject.Named;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import org.apache.maven.artifact.Artifact;
import org.apache.maven.enforcer.rule.api.EnforcerRuleException;
import org.apache.maven.enforcer.rules.dependency.ResolverUtil;
import org.apache.maven.project.MavenProject;
import org.eclipse.aether.graph.DependencyNode;

/**
 * Bans <em>split packages</em>: a package contained in more than one Java module. The boot layer
 * rejects two modules on the module path that contain the same package
 * ({@code java.lang.module.ResolutionException}), and if the offending module happens not to be
 * {@code requires}d, the build stays green while a type or endpoint is silently absent at runtime.
 * Split packages are typically introduced by accident — a code generator, a shaded/unpacked
 * dependency, or a copied resource placing classes of a foreign package into the project's output.
 *
 * <p>The rule intersects the package sets of the project's compiled output(s) (classic layout and
 * the Maven&nbsp;4 module source hierarchy) and of every resolved dependency (all transitive scopes
 * except {@code test}) — deliberately <em>not</em> only the {@code requires}d modules, which is
 * exactly what catches the silent variant. An overlap is an <em>error</em> only when both owners end
 * up on the module path <em>and</em> at least one of them is the project's own output or a module the
 * project actually {@code requires}: those are the overlaps that break the project's module graph.
 * Two dependency modules that nobody {@code requires}, and any overlap involving a plain classpath
 * artifact, are legal today and reported at {@code <classpathSeverity>} (default {@code warn}) as a
 * modularization hazard. A non-modular project (no output carries a module descriptor) builds nothing
 * on the module path, so all of its overlaps are classpath overlaps.</p>
 */
@Named("banSplitPackages")
public final class BanSplitPackages extends AbstractModuleInfoRule {

    /** Severity for overlaps involving an artifact that is not on the module path. */
    private static final String SEVERITY_WARN = "warn";

    private static final String SEVERITY_ERROR = "error";
    private static final String SEVERITY_IGNORE = "ignore";

    /**
     * Severity for overlaps involving a non-modular (classpath) artifact:
     * {@code warn} (default), {@code error} or {@code ignore}.
     */
    private String classpathSeverity = SEVERITY_WARN;

    /** Packages permitted to overlap. */
    private List<String> allowedSplitPackages = new ArrayList<>();

    /** Module names whose artifacts are excluded from the check. */
    private List<String> ignoredModules = new ArrayList<>();

    /** Dependencies excluded from the check, as {@code groupId:artifactId}. */
    private List<String> ignoredArtifacts = new ArrayList<>();

    private final ResolverUtil resolverUtil;

    @Inject
    public BanSplitPackages(MavenProject project, ResolverUtil resolverUtil) {
        super(project);
        this.resolverUtil = resolverUtil;
    }

    public void setClasspathSeverity(String classpathSeverity) {
        this.classpathSeverity = classpathSeverity;
    }

    public void setAllowedSplitPackages(List<String> allowedSplitPackages) {
        this.allowedSplitPackages = allowedSplitPackages;
    }

    public void setIgnoredModules(List<String> ignoredModules) {
        this.ignoredModules = ignoredModules;
    }

    public void setIgnoredArtifacts(List<String> ignoredArtifacts) {
        this.ignoredArtifacts = ignoredArtifacts;
    }

    /** One holder of a package set: a project module output or a dependency artifact. */
    private static final class PackageOwner {
        private final String display;
        private final JavaModuleInfo module;
        private final boolean automatic;
        private final boolean projectOutput;
        private final Set<String> packages;

        private PackageOwner(
                String display, JavaModuleInfo module, boolean automatic, boolean projectOutput, Set<String> packages) {
            this.display = display;
            this.module = module;
            this.automatic = automatic;
            this.projectOutput = projectOutput;
            this.packages = packages;
        }
    }

    /** One detected overlap. */
    private static final class Overlap {
        private final String packageName;
        private final PackageOwner first;
        private final PackageOwner second;
        /** Both owners resolve onto the module path; only then can the clash break module resolution. */
        private final boolean bothOnModulePath;
        /** A build error: {@link #bothOnModulePath} and one side anchors the project's module graph. */
        private final boolean error;

        private Overlap(
                String packageName, PackageOwner first, PackageOwner second, boolean bothOnModulePath, boolean error) {
            this.packageName = packageName;
            this.first = first;
            this.second = second;
            this.bothOnModulePath = bothOnModulePath;
            this.error = error;
        }

        private String describe() {
            return "package " + packageName + " is contained in " + first.display + " and " + second.display;
        }

        /** The warning wording for an overlap demoted to {@code <classpathSeverity>}. */
        private String hazardNote() {
            return bothOnModulePath
                    ? "both modules are on the module path but neither is required by the project; legal today, "
                            + "but a resolution error the moment either side is required"
                    : "legal on the classpath, but will break a move to the module path";
        }

        /** The short label naming why the overlap is not an outright error. */
        private String classpathSeverityLabel() {
            return bothOnModulePath ? "unrequired module-path overlap" : "classpath overlap";
        }
    }

    @Override
    public void execute() throws EnforcerRuleException {
        if (!Arrays.asList(SEVERITY_WARN, SEVERITY_ERROR, SEVERITY_IGNORE).contains(classpathSeverity)) {
            throw new EnforcerRuleException(
                    "Invalid <classpathSeverity> '" + classpathSeverity + "': use warn, error or ignore");
        }

        List<PackageOwner> owners = new ArrayList<>();
        Set<String> projectRequires = new HashSet<>();
        boolean projectModular = collectProjectOutputs(owners, projectRequires);
        collectDependencies(owners);

        List<Overlap> overlaps = findOverlaps(owners, projectModular, projectRequires);
        report(overlaps);
    }

    /**
     * One package owner per compiled project output; also accumulates the project's {@code requires}.
     *
     * @return {@code true} if at least one project output carries a module descriptor. A project where
     *         none does is non-modular: it builds nothing on the module path, so every overlap it has is
     *         a classpath overlap.
     */
    private boolean collectProjectOutputs(List<PackageOwner> owners, Set<String> projectRequires)
            throws EnforcerRuleException {
        List<ModuleOutput> outputs = moduleOutputs();
        warnIfNothingInspected(outputs);
        boolean projectModular = false;
        for (ModuleOutput output : outputs) {
            JavaModuleInfo module = output.moduleInfo();
            projectModular |= module != null;
            Set<String> packages = ArtifactModuleScanner.collectDirectoryPackages(output.root());
            if (module != null) {
                projectRequires.addAll(module.requires());
            }
            if (module == null && packages.isEmpty()) {
                continue; // e.g. an empty output directory
            }
            String display = module != null
                    ? "module " + module.name() + " (project output "
                            + output.root().getName() + ")"
                    : "the non-modular project output " + output.root();
            if (module != null && ignoredModules.contains(module.name())) {
                continue;
            }
            // The compiled module-info's package list is only finalized at packaging time, and
            // offending classes are frequently added after compile (generation, copy) — so the
            // walked directory content is authoritative, not the descriptor.
            owners.add(new PackageOwner(display, module, false, true, packages));
        }
        return projectModular;
    }

    /** One package owner per resolved declared dependency (test scope excluded). */
    private void collectDependencies(List<PackageOwner> owners) throws EnforcerRuleException {
        DependencyNode root =
                resolverUtil.resolveTransitiveDependencies(false, true, false, Arrays.asList(Artifact.SCOPE_TEST));
        Map<File, String> artifactFiles = new LinkedHashMap<>();
        collectArtifactFiles(root, true, artifactFiles, new HashSet<>());
        for (Map.Entry<File, String> entry : artifactFiles.entrySet()) {
            File file = entry.getKey();
            String id = entry.getValue();
            if (!file.isDirectory() && !file.getName().endsWith(".jar")) {
                continue;
            }
            ArtifactModuleScanner.ScannedArtifact scanned;
            try {
                scanned = ArtifactModuleScanner.scan(file);
            } catch (IOException e) {
                throw new EnforcerRuleException("Failed to scan dependency " + id + ": " + e.getMessage(), e);
            }
            JavaModuleInfo module = scanned.moduleInfo();
            if (module != null && ignoredModules.contains(module.name())) {
                continue;
            }
            String display = module != null
                    ? "module " + module.name() + " (" + id + (scanned.isAutomatic() ? ", automatic)" : ")")
                    : "the non-modular dependency " + id;
            owners.add(new PackageOwner(display, module, scanned.isAutomatic(), false, scanned.packages()));
        }
    }

    private void collectArtifactFiles(
            DependencyNode node, boolean isRoot, Map<File, String> collected, Set<DependencyNode> visited) {
        if (!visited.add(node)) {
            return;
        }
        if (!isRoot && node.getArtifact() != null) {
            org.eclipse.aether.artifact.Artifact artifact = node.getArtifact();
            if (artifact.getFile() != null
                    && !ignoredArtifacts.contains(artifact.getGroupId() + ":" + artifact.getArtifactId())) {
                collected.putIfAbsent(artifact.getFile(), artifact.toString());
            }
        }
        for (DependencyNode child : node.getChildren()) {
            collectArtifactFiles(child, false, collected, visited);
        }
    }

    private List<Overlap> findOverlaps(List<PackageOwner> owners, boolean projectModular, Set<String> projectRequires) {
        List<Overlap> overlaps = new ArrayList<>();
        for (int i = 0; i < owners.size(); i++) {
            for (int j = i + 1; j < owners.size(); j++) {
                PackageOwner first = owners.get(i);
                PackageOwner second = owners.get(j);
                Set<String> shared = new TreeSet<>(first.packages);
                shared.retainAll(second.packages);
                shared.removeAll(allowedSplitPackages);
                if (shared.isEmpty()) {
                    continue;
                }
                boolean bothOnModulePath = isOnModulePath(first, projectModular, projectRequires)
                        && isOnModulePath(second, projectModular, projectRequires);
                // An overlap breaks resolution only when it reaches the project's module graph: at least
                // one side must be the project's own output or a module the project requires. Two
                // dependency modules that nobody requires cannot clash at resolution today, so they are a
                // <classpathSeverity> hazard rather than an error.
                boolean error =
                        bothOnModulePath && (isAnchored(first, projectRequires) || isAnchored(second, projectRequires));
                for (String packageName : shared) {
                    overlaps.add(new Overlap(packageName, first, second, bothOnModulePath, error));
                }
            }
        }
        return overlaps;
    }

    /**
     * Whether the owner ends up on the module path. A non-modular project (no output carries a
     * descriptor) builds nothing on the module path, so every owner is on the classpath. Otherwise an
     * explicit module always is (for the silent variant it is exactly the not-{@code requires}d explicit
     * module that breaks late); an automatic module only when the project actually {@code requires} its
     * derived name; a non-modular artifact never does.
     */
    private boolean isOnModulePath(PackageOwner owner, boolean projectModular, Set<String> projectRequires) {
        if (!projectModular || owner.module == null) {
            return false;
        }
        return !owner.automatic || projectRequires.contains(owner.module.name());
    }

    /**
     * Whether the owner anchors the project's module graph — it is the project's own output, or a module
     * the project actually {@code requires}. A module-path overlap is an error only when at least one
     * side anchors it; two unrequired dependency modules cannot break resolution and are reported at
     * {@code <classpathSeverity>} instead. Only the project's direct {@code requires} count here, which
     * errs on the quiet side (see the rule documentation).
     */
    private boolean isAnchored(PackageOwner owner, Set<String> projectRequires) {
        return owner.projectOutput || (owner.module != null && projectRequires.contains(owner.module.name()));
    }

    private void report(List<Overlap> overlaps) throws EnforcerRuleException {
        Set<String> failures = new LinkedHashSet<>();
        for (Overlap overlap : overlaps) {
            if (overlap.error) {
                failures.add(overlap.describe());
            } else if (SEVERITY_ERROR.equals(classpathSeverity)) {
                failures.add(overlap.describe() + " (" + overlap.classpathSeverityLabel()
                        + ", <classpathSeverity> is 'error')");
            } else if (SEVERITY_WARN.equals(classpathSeverity)) {
                getLog().warn(ruleName() + ": " + overlap.describe() + " — " + overlap.hazardNote());
            }
        }
        if (!failures.isEmpty()) {
            String message = getMessage();
            StringBuilder buf = new StringBuilder(
                    message != null
                            ? message
                            : "Split package(s) found — a package must belong to exactly one module:");
            for (String failure : failures) {
                buf.append(System.lineSeparator()).append("  ").append(failure);
            }
            if (message == null) {
                buf.append(System.lineSeparator())
                        .append("Move the offending classes into the module that owns the package, or list the ")
                        .append("package in <allowedSplitPackages> if the overlap is intentional.");
            }
            throw new EnforcerRuleException(buf.toString());
        }
    }

    @Override
    public String toString() {
        return String.format(
                "BanSplitPackages[classpathSeverity=%s, allowedSplitPackages=%s, ignoredModules=%s, "
                        + "ignoredArtifacts=%s, message=%s]",
                classpathSeverity, allowedSplitPackages, ignoredModules, ignoredArtifacts, getMessage());
    }
}
