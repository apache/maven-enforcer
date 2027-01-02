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

import java.io.EOFException;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.function.Predicate;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.apache.maven.RepositoryUtils;
import org.apache.maven.enforcer.rule.api.EnforcerLogger;
import org.apache.maven.enforcer.rule.api.EnforcerRuleException;
import org.apache.maven.enforcer.rules.AbstractStandardEnforcerRule;
import org.apache.maven.enforcer.rules.utils.ArtifactMatcher;
import org.apache.maven.enforcer.rules.utils.ArtifactUtils;
import org.apache.maven.execution.MavenSession;
import org.eclipse.aether.graph.Dependency;
import org.eclipse.aether.graph.DependencyNode;
import org.eclipse.aether.graph.DependencyVisitor;
import org.eclipse.aether.util.artifact.ArtifactIdUtils;
import org.eclipse.aether.util.graph.visitor.TreeDependencyVisitor;
import org.eclipse.sisu.Priority;

import static java.util.Objects.requireNonNull;

/**
 * Enforcer rule that will check the bytecode version of each class of each dependency. A dependency is either a
 * {@code .jar} file or, for a module of the current reactor, the directory holding its classes, for example
 * {@code target/classes}. In a reactor the rule must run after the {@code compile} phase to see such classes.
 *
 * @see <a href="http://en.wikipedia.org/wiki/Java_class_file#General_layout">Java class file general layout</a>
 * @since 3.6.3
 */
@Priority(10) // if both mojohaus and this one are present, this prevails
@Named("enforceBytecodeVersion")
public class EnforceBytecodeVersion extends AbstractStandardEnforcerRule {
    /**
     * Default ignores when validating against jdk < 9 because <code>module-info.class</code> will always have level 1.9.
     */
    private static final String[] DEFAULT_CLASSES_IGNORE_BEFORE_JDK_9 = {"module-info"};

    private static final Pattern MULTI_RELEASE = Pattern.compile("META-INF/versions/(\\d+)/.*");

    /**
     * A {@code META-INF/versions/N/} segment below some other directory. A Multi-Release JAR only looks for it at the
     * root, so such an entry names a package that can never be loaded.
     */
    private static final Pattern NESTED_MULTI_RELEASE = Pattern.compile(".+/META-INF/versions/\\d+/.*");

    private static final Map<String, Integer> JDK_TO_MAJOR_VERSION_NUMBER_MAPPING = new LinkedHashMap<>();

    static {
        JDK_TO_MAJOR_VERSION_NUMBER_MAPPING.put("1.1", 45);
        JDK_TO_MAJOR_VERSION_NUMBER_MAPPING.put("1.2", 46);
        JDK_TO_MAJOR_VERSION_NUMBER_MAPPING.put("1.3", 47);
        JDK_TO_MAJOR_VERSION_NUMBER_MAPPING.put("1.4", 48);
        JDK_TO_MAJOR_VERSION_NUMBER_MAPPING.put("1.5", 49);
        // Java6
        JDK_TO_MAJOR_VERSION_NUMBER_MAPPING.put("1.6", 50);
        JDK_TO_MAJOR_VERSION_NUMBER_MAPPING.put("6", 50);
        // Java7
        JDK_TO_MAJOR_VERSION_NUMBER_MAPPING.put("1.7", 51);
        JDK_TO_MAJOR_VERSION_NUMBER_MAPPING.put("7", 51);
        // Java8
        JDK_TO_MAJOR_VERSION_NUMBER_MAPPING.put("8", 52);
        JDK_TO_MAJOR_VERSION_NUMBER_MAPPING.put("1.8", 52);
        // Java9
        JDK_TO_MAJOR_VERSION_NUMBER_MAPPING.put("9", 53);
        JDK_TO_MAJOR_VERSION_NUMBER_MAPPING.put("1.9", 53);
    }

    /**
     * Visible for testing.
     */
    static String renderVersion(int major, int minor) {
        if (minor == 0) {
            if (major > 52) {
                return "JDK " + (major - 44);
            }
            for (Map.Entry<String, Integer> entry : JDK_TO_MAJOR_VERSION_NUMBER_MAPPING.entrySet()) {
                if (major == entry.getValue()) {
                    return "JDK " + entry.getKey();
                }
            }
        }
        return major + "." + minor;
    }

    /**
     * Visible for testing.
     */
    static Integer decodeMajorVersion(String version) {
        Integer major = JDK_TO_MAJOR_VERSION_NUMBER_MAPPING.get(version);
        if (major == null) {
            try {
                major = Integer.parseInt(version);
                major = major < 8 ? null : major + 44;
            } catch (NumberFormatException e) {
                // ignore, will return null
            }
        }
        return major;
    }

    /**
     * Custom message, optional. If configured, will be present on first line of the error message.
     */
    private String message;

    /**
     * JDK version as used for example in the maven-compiler-plugin: 8, 11 and so on. If in need of more precise
     * configuration please see {@link #maxJavaMajorVersionNumber} and {@link #maxJavaMinorVersionNumber} Mandatory if
     * {@link #maxJavaMajorVersionNumber} not specified.
     */
    private String maxJdkVersion;

    /**
     * If unsure, don't use that parameter. Better look at {@link #maxJdkVersion}. Mandatory if {@link #maxJdkVersion}
     * is not specified. see http://en.wikipedia.org/wiki/Java_class_file#General_layout
     */
    private int maxJavaMajorVersionNumber = -1;

    /**
     * This parameter is here for potentially advanced use cases, but it seems like it is actually always 0.
     *
     * @see #maxJavaMajorVersionNumber
     * @see <a href="https://en.wikipedia.org/wiki/Java_class_file#General_layout">Java class file general layout</a>
     */
    private int maxJavaMinorVersionNumber = 0;

    /**
     * Specify the excluded dependencies. This can be a list of artifacts in the format
     * <code>groupId[:artifactId][:version]</code>. Any of the sections can be a wildcard
     * by using '*' (ie group:*:1.0) <br>
     */
    private List<String> excludes = null;

    /**
     * Specify the included dependencies. This can be a list of artifacts in the format
     * <code>groupId[:artifactId][:version]</code>. Any of the sections can be a wildcard
     * by using '*' (ie group:*:1.0) <br>
     * Includes override the exclude rules. It is meant to allow wide exclusion rules
     * with wildcards and still allow a
     * smaller set of includes. <br>
     * For example, to ban all xerces except xerces-api -&gt; exclude "xerces", include "xerces:xerces-api"
     */
    private List<String> includes = null;

    /**
     * List of classes to fully ignore, interpreted as regular expression.
     */
    private List<String> ignoreClasses;

    /**
     * List of dependency scopes, to include dependencies in it. Default is to include all scopes.
     */
    private List<String> scopes;

    /**
     * List of dependency scopes, to ignore dependencies in it. Default is to not exclude any scope. Excluding
     * scopes like {@code ["test", "provided"]} is usually right thing to do.
     */
    private List<String> ignoredScopes;

    /**
     * If set, will ignore optional dependencies of the project.
     */
    private boolean ignoreOptionals = false;

    /**
     * If set, transitive hull of project is being processed, otherwise only direct dependencies.
     * Default is {@code true}.
     */
    private boolean searchTransitive = true;

    /**
     * Process module-info and Multi-Release JAR classes if {@code true}.
     */
    private boolean strict = false;

    /**
     * Optimization to calculate same JAR with same options once per session, by default is enabled.
     */
    private boolean processOncePerSession = true;

    // ---

    /**
     * Internal: strings (regexp expressions) are collected here to ignore matched classes.
     */
    private final List<String> ignorableClassesPatterns = new ArrayList<>();

    private final MavenSession session;

    private final ResolverUtil resolverUtil;

    @Inject
    EnforceBytecodeVersion(MavenSession session, ResolverUtil resolverUtil) {
        this.session = requireNonNull(session);
        this.resolverUtil = requireNonNull(resolverUtil);
    }

    @Override
    public void execute() throws EnforcerRuleException {
        validateAndPopulateParameters();

        List<Dependency> dependencies = null;
        if (!searchTransitive) {
            dependencies = ArtifactUtils.getDirectDependencyArtifacts(session.getCurrentProject()).stream()
                    .filter(ma -> !(ignoreOptionals && ma.isOptional()))
                    .filter(ma -> ignoredScopes == null || !ignoredScopes.contains(ma.getScope()))
                    .map(ma -> new Dependency(RepositoryUtils.toArtifact(ma), ma.getScope(), ma.isOptional()))
                    .collect(Collectors.toList());
        } else {
            dependencies = dependencyGraphToList(resolverUtil.resolveTransitiveDependencies(
                    false, true, ignoreOptionals, ignoredScopes == null ? Collections.emptyList() : ignoredScopes));
        }
        List<Dependency> foundExcludes = checkDependencies(filterDependencies(dependencies));
        // if any are found, fail the check but list all of them
        if (!foundExcludes.isEmpty()) {
            StringBuilder buf = new StringBuilder();
            if (message != null) {
                buf.append(message).append("\n");
            }
            for (Dependency dependency : foundExcludes) {
                buf.append("Found Banned Dependency: ")
                        .append(ArtifactIdUtils.toId(dependency.getArtifact()))
                        .append("\n");
            }
            message = buf + "Use 'mvn dependency:tree' to locate the source of the banned dependencies.";

            throw new EnforcerRuleException(message);
        }
    }

    private void validateAndPopulateParameters() throws EnforcerRuleException {
        if (maxJdkVersion != null && maxJavaMajorVersionNumber != -1) {
            throw new IllegalArgumentException("Only maxJdkVersion or maxJavaMajorVersionNumber "
                    + "configuration parameters should be set. Not both.");
        }
        if (maxJdkVersion == null && maxJavaMajorVersionNumber == -1) {
            throw new IllegalArgumentException(
                    "Exactly one of maxJdkVersion or maxJavaMajorVersionNumber options should be set.");
        }
        if (maxJdkVersion != null) {
            Integer needle = decodeMajorVersion(maxJdkVersion);
            if (needle == null) {
                throw new IllegalArgumentException(
                        "Unknown JDK version given. Should be something like \"8\", \"11\", \"17\", \"21\" ..");
            }
            maxJavaMajorVersionNumber = needle;
            if (!strict && needle < 53) {
                getLog().debug("Ignore: module-info (target < Java 8)");
                ignorableClassesPatterns.addAll(Arrays.asList(DEFAULT_CLASSES_IGNORE_BEFORE_JDK_9));
            }
        }
        if (maxJavaMajorVersionNumber == -1) {
            throw new EnforcerRuleException("maxJavaMajorVersionNumber must be set in the plugin configuration");
        }
        if (ignoreClasses != null) {
            ignorableClassesPatterns.addAll(ignoreClasses);
        }
    }

    private List<Dependency> checkDependencies(List<Dependency> dependencies) throws EnforcerRuleException {
        long beforeCheck = System.currentTimeMillis();
        List<Dependency> problematic = new ArrayList<>();
        for (Dependency dependency : dependencies) {
            getLog().debug("Analyzing artifact " + dependency);
            String problem = isBadDependency(dependency);
            if (problem != null) {
                getLog().info(problem);
                problematic.add(dependency);
            }
        }
        getLog().debug("Bytecode version analysis took " + (System.currentTimeMillis() - beforeCheck) + " ms");
        return problematic;
    }

    private String isBadDependency(Dependency d) throws EnforcerRuleException {
        if (d.getArtifact() == null) {
            return null;
        }
        File f = d.getArtifact().getFile();
        if (f == null && !searchTransitive) {
            f = resolverUtil.resolveArtifact(d.getArtifact()).getFile();
        }
        getLog().debug("isBadDependency() a:" + d + " Artifact getFile():"
                + d.getArtifact().getFile());
        if (f == null) {
            // This happens if someone defines dependencies instead of dependencyManagement in a pom file
            // which packaging type is pom.
            return null;
        }
        if (!f.isDirectory() && !f.getName().endsWith(".jar")) {
            return null;
        }
        // check did we do this already?
        ChecksOptions checksOptions = new ChecksOptions(
                ArtifactIdUtils.toId(d.getArtifact()),
                f,
                ignorableClassesPatterns,
                maxJavaMajorVersionNumber,
                maxJavaMinorVersionNumber,
                strict);

        ConcurrentMap<ChecksOptions, Boolean> performedChecks =
                (ConcurrentMap<ChecksOptions, Boolean>) session.getRepositorySession()
                        .getData()
                        .computeIfAbsent(getClass().getSimpleName(), ConcurrentHashMap::new);
        if (processOncePerSession && performedChecks.putIfAbsent(checksOptions, Boolean.TRUE) != null) {
            // we already performed checks on this file with these parameters
            return null;
        }

        return performCheck(getLog(), checksOptions);
    }

    /**
     * Input is Dependency file or classes directory, and it may have been inspected already, but, in multi-module environment the configuration
     * may be different. Hence, we create a "key" out of config and dependency path, and if already inspected, we
     * skip on doing same job over and over again.
     */
    static final class ChecksOptions {
        private final String id;
        private final File file;
        private final List<String> ignorableClasses;
        private final int maxJavaMajorVersionNumber;
        private final int maxJavaMinorVersionNumber;
        private final boolean strict;

        ChecksOptions(
                String id,
                File file,
                List<String> ignorableClasses,
                int maxJavaMajorVersionNumber,
                int maxJavaMinorVersionNumber,
                boolean strict) {
            this.id = id;
            this.file = file;
            this.ignorableClasses = ignorableClasses;
            this.maxJavaMajorVersionNumber = maxJavaMajorVersionNumber;
            this.maxJavaMinorVersionNumber = maxJavaMinorVersionNumber;
            this.strict = strict;
        }

        @Override
        public boolean equals(Object o) {
            if (!(o instanceof ChecksOptions)) {
                return false;
            }
            ChecksOptions that = (ChecksOptions) o;
            return maxJavaMajorVersionNumber == that.maxJavaMajorVersionNumber
                    && maxJavaMinorVersionNumber == that.maxJavaMinorVersionNumber
                    && strict == that.strict
                    && Objects.equals(id, that.id)
                    && Objects.equals(file, that.file)
                    && Objects.equals(ignorableClasses, that.ignorableClasses);
        }

        @Override
        public int hashCode() {
            return Objects.hash(
                    id, file, ignorableClasses, maxJavaMajorVersionNumber, maxJavaMinorVersionNumber, strict);
        }
    }

    /**
     * Convert a wildcard into a regex.
     *
     * @param wildcard the wildcard to convert.
     * @return the equivalent regex.
     */
    private static String asRegex(String wildcard) {
        StringBuilder result = new StringBuilder(wildcard.length());
        result.append('^');
        for (int index = 0; index < wildcard.length(); index++) {
            char character = wildcard.charAt(index);
            switch (character) {
                case '*':
                    result.append(".*");
                    break;
                case '?':
                    result.append(".");
                    break;
                case '$':
                case '(':
                case ')':
                case '.':
                case '[':
                case '\\':
                case ']':
                case '^':
                case '{':
                case '|':
                case '}':
                    result.append("\\");
                default:
                    result.append(character);
                    break;
            }
        }
        result.append("(\\.class)?");
        result.append('$');
        return result.toString();
    }

    /**
     * Visible for testing.
     */
    static String performCheck(EnforcerLogger log, ChecksOptions options) throws EnforcerRuleException {
        Predicate<String> ignorableClasses = s -> false;
        for (String ignorableClass : options.ignorableClasses) {
            Pattern pattern = Pattern.compile(asRegex(ignorableClass.replace('.', '/')));
            ignorableClasses = ignorableClasses.or(s -> pattern.matcher(s).matches());
        }
        if (options.file.isDirectory()) {
            return performDirectoryCheck(log, options, ignorableClasses);
        }
        try (JarFile jarFile = new JarFile(options.file)) {
            log.debug(options.file.getName() + " => " + options.file.getPath());
            for (Enumeration<JarEntry> e = jarFile.entries(); e.hasMoreElements(); ) {
                JarEntry entry = e.nextElement();
                if (!entry.isDirectory()
                        && entry.getName().endsWith(".class")
                        && !ignorableClasses.test(entry.getName())) {
                    byte[] header;
                    try (InputStream is = jarFile.getInputStream(entry)) {
                        header = readClassFileHeader(is, options.file);
                    }
                    String problem = checkClassFileVersion(log, options, entry.getName(), header);
                    if (problem != null) {
                        return problem;
                    }
                }
            }
        } catch (IOException e) {
            throw new EnforcerRuleException("IOException while reading " + options.file, e);
        } catch (IllegalArgumentException e) {
            throw new EnforcerRuleException("Error while reading " + options.file, e);
        }
        return null;
    }

    /**
     * Scans the {@code .class} files below a directory dependency, for example {@code target/classes} of a module
     * of the current reactor.
     */
    private static String performDirectoryCheck(
            EnforcerLogger log, ChecksOptions options, Predicate<String> ignorableClasses)
            throws EnforcerRuleException {
        log.debug(options.file.getName() + " => " + options.file.getPath());
        Path root = options.file.toPath();
        List<Path> classFiles;
        try (Stream<Path> paths = Files.walk(root)) {
            classFiles = paths.filter(p -> p.getFileName().toString().endsWith(".class") && Files.isRegularFile(p))
                    .sorted()
                    .collect(Collectors.toList());
        } catch (IOException e) {
            throw new EnforcerRuleException("IOException while reading " + options.file, e);
        }
        for (Path classFile : classFiles) {
            StringBuilder name = new StringBuilder();
            for (Path segment : root.relativize(classFile)) {
                if (name.length() > 0) {
                    name.append('/');
                }
                name.append(segment);
            }
            if (ignorableClasses.test(name.toString())) {
                continue;
            }
            try (InputStream is = Files.newInputStream(classFile)) {
                String problem = checkClassFileVersion(
                        log, options, name.toString(), readClassFileHeader(is, classFile.toFile()));
                if (problem != null) {
                    return problem;
                }
            } catch (IOException e) {
                throw new EnforcerRuleException("IOException while reading " + classFile, e);
            }
        }
        return null;
    }

    private static byte[] readClassFileHeader(InputStream is, File source) throws IOException {
        byte[] magicAndClassFileVersion = new byte[8];
        int total = magicAndClassFileVersion.length;
        while (total > 0) {
            int read = is.read(magicAndClassFileVersion, magicAndClassFileVersion.length - total, total);
            if (read == -1) {
                throw new EOFException(source.toString());
            }
            total -= read;
        }
        return magicAndClassFileVersion;
    }

    private static String checkClassFileVersion(
            EnforcerLogger log, ChecksOptions options, String entryName, byte[] magicAndClassFileVersion) {
        int minor = (magicAndClassFileVersion[4] << 8) + magicAndClassFileVersion[5];
        int major = (magicAndClassFileVersion[6] << 8) + magicAndClassFileVersion[7];

        // Assuming regex match is more expensive, verify bytecode versions first

        if ((major > options.maxJavaMajorVersionNumber)
                || (major == options.maxJavaMajorVersionNumber && minor > options.maxJavaMinorVersionNumber)) {

            Matcher matcher = MULTI_RELEASE.matcher(entryName);

            if (!options.strict && matcher.matches()) {
                Integer maxExpectedMajor = decodeMajorVersion(matcher.group(1));

                if (maxExpectedMajor == null) {
                    log.warn("Unknown bytecodeVersion for " + options.id
                            + " : " + entryName + ": got " + maxExpectedMajor
                            + " class-file-version");
                } else if (major > maxExpectedMajor) {
                    log.warn("Invalid bytecodeVersion for " + options.id
                            + " : " + entryName + ": expected lower or equal to " + maxExpectedMajor
                            + ", but was " + major);
                }
            } else if (!options.strict
                    && NESTED_MULTI_RELEASE.matcher(entryName).matches()) {
                log.debug("Skipping " + entryName + " of " + options.id
                        + ": a nested META-INF/versions entry is never loaded");
            } else {
                return "Restricted to "
                        + renderVersion(options.maxJavaMajorVersionNumber, options.maxJavaMinorVersionNumber)
                        + " yet " + options.id + " contains " + entryName
                        + " targeted to "
                        + renderVersion(major, minor);
            }
        }
        return null;
    }

    private List<Dependency> dependencyGraphToList(DependencyNode root) {
        ArrayList<Dependency> result = new ArrayList<>();
        DependencyVisitor visitor = new DependencyVisitor() {
            @Override
            public boolean visitEnter(DependencyNode node) {
                // the root node is the project itself, not a dependency
                if (node.getDependency() != null) {
                    result.add(node.getDependency());
                }
                return true;
            }

            @Override
            public boolean visitLeave(DependencyNode node) {
                return true;
            }
        };
        root.accept(new TreeDependencyVisitor(visitor));
        return result;
    }

    private List<Dependency> filterDependencies(List<Dependency> dependencies) {
        ArtifactMatcher excludedArtifactMatcher = null;
        if (includes != null || excludes != null) {
            // ArtifactMatcher returns true for artifacts selected by excludes unless an
            // include overrides that exclusion. Those artifacts must be skipped here.
            excludedArtifactMatcher = new ArtifactMatcher(excludes, includes);
        }

        List<Dependency> filteredDependencies = new ArrayList<>();
        for (Dependency dependency : dependencies) {
            if (excludedArtifactMatcher != null
                    && excludedArtifactMatcher.match(ArtifactUtils.toArtifact(dependency))) {
                getLog().debug("Skipping excluded dependency " + dependency);
                continue;
            }
            if (scopes != null && !scopes.contains(dependency.getScope())) {
                getLog().debug("Skipping " + dependency + " due to scope");
                continue;
            }
            filteredDependencies.add(dependency);
        }
        return filteredDependencies;
    }
}
