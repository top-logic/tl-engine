/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.build.maven.versioninfo;

import static org.junit.Assert.*;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.Reader;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.apache.maven.artifact.Artifact;
import org.apache.maven.artifact.DefaultArtifact;
import org.apache.maven.artifact.handler.DefaultArtifactHandler;
import org.apache.maven.execution.DefaultMavenExecutionRequest;
import org.apache.maven.execution.MavenSession;
import org.apache.maven.model.Build;
import org.apache.maven.model.License;
import org.apache.maven.model.Model;
import org.apache.maven.model.Organization;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugin.logging.SystemStreamLog;
import org.apache.maven.project.MavenProject;
import org.apache.maven.project.ProjectBuilder;
import org.apache.maven.project.ProjectBuildingException;
import org.apache.maven.project.ProjectBuildingResult;
import org.apache.maven.shared.dependency.graph.DependencyCollectorBuilder;
import org.apache.maven.shared.dependency.graph.DependencyNode;
import org.apache.maven.shared.dependency.graph.internal.DefaultDependencyNode;
import org.cyclonedx.model.Bom;
import org.cyclonedx.model.Component;
import org.cyclonedx.model.Dependency;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import com.top_logic.build.maven.sbom.Library;
import com.top_logic.build.maven.sbom.SbomReader;
import com.top_logic.build.maven.sbom.VersionInfoWriter;

/**
 * Test case for {@link CreateVersionInfo}.
 */
public class TestCreateVersionInfo {

	private static final String GROUP = "test.group";

	private static final String APP_VERSION = "1.0.0";

	/** List of the NPM packages of a module, written by <code>npm sbom</code>. */
	private static final String REACT_LIST = "react";

	/** List of another module that shares packages with {@link #REACT_LIST}. */
	private static final String EDITOR_LIST = "editor";

	private static final String TEST_SCOPE = "test";

	/** Directory for the modules created by the test. */
	@Rule
	public TemporaryFolder _tmp = new TemporaryFolder();

	private final Set<Artifact> _artifacts = new LinkedHashSet<>();

	private final Map<String, Model> _models = new LinkedHashMap<>();

	private final List<String> _warnings = new ArrayList<>();

	private DependencyNode _graph;

	private CreateVersionInfo _mojo;

	private Path _classes;

	private File _versionFile;

	/** Sets up the goal for an application without dependencies. */
	@Before
	public void setUp() throws Exception {
		_classes = _tmp.newFolder("classes").toPath();
		_versionFile = new File(_tmp.getRoot(), "out/license/version.json");

		Model app = model("app", APP_VERSION, license("AGPL-3.0-only", "https://www.gnu.org/licenses/agpl-3.0.txt"));
		Build build = new Build();
		build.setOutputDirectory(_classes.toString());
		app.setBuild(build);
		MavenProject project = new MavenProject(app);
		project.setArtifacts(_artifacts);

		_mojo = new CreateVersionInfo();
		_mojo.setLog(new SystemStreamLog() {
			@Override
			public void warn(CharSequence content) {
				_warnings.add(content.toString());
			}
		});
		set("project", project);
		set("versionFile", _versionFile);
		set("excludedScopes", "test,provided");
		set("buildQualifier", "build-1");
		set("session", session(project));
		set("pomRemoteRepositories", List.of());
		set("mavenProjectBuilder", Proxy.newProxyInstance(getClass().getClassLoader(),
			new Class<?>[] { ProjectBuilder.class }, (proxy, method, args) -> build((Artifact) args[0])));
		set("dependencyCollectorBuilder", (DependencyCollectorBuilder) request -> graph());
	}

	@SuppressWarnings("deprecation")
	private static MavenSession session(MavenProject project) {
		return new MavenSession(null, new DefaultMavenExecutionRequest(), null, List.of(project));
	}

	private Object build(Artifact artifact) throws ProjectBuildingException {
		Model model = _models.get(artifact.getArtifactId());
		if (model == null) {
			throw new ProjectBuildingException(artifact.getArtifactId(), "No such POM.", (Throwable) null);
		}
		return Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[] { ProjectBuildingResult.class },
			(proxy, method, args) -> method.getName().equals("getProject") ? new MavenProject(model) : null);
	}

	/** The dependency graph set by the test, by default one with all artifacts as direct dependencies. */
	private DependencyNode graph() {
		if (_graph != null) {
			return _graph;
		}
		return node(new DefaultArtifact(GROUP, "app", APP_VERSION, null, "jar", null, new DefaultArtifactHandler("jar")),
			_artifacts.stream().map(artifact -> node(artifact)).toArray(DependencyNode[]::new));
	}

	private static DependencyNode node(Artifact artifact, DependencyNode... children) {
		DefaultDependencyNode result = new DefaultDependencyNode(null, artifact, null, null, null);
		result.setChildren(List.of(children));
		return result;
	}

	private static DependencyNode node(String artifactId, String version, DependencyNode... children) {
		return node(new DefaultArtifact(GROUP, artifactId, version, Artifact.SCOPE_COMPILE, "jar", null,
			new DefaultArtifactHandler("jar")), children);
	}

	/** Lists of several modules are merged, a package shipped by both is contained once. */
	@Test
	public void testMerge() throws Exception {
		addModule("react-module", REACT_LIST);
		addPlainModule("plain-module");
		addModule("editor-module", EDITOR_LIST);

		_mojo.execute();

		List<String> expected = List.of(
			"react-module 2.0.0", "plain-module 2.0.0", "editor-module 2.0.0",
			"@floating-ui/core 1.8.0", "@floating-ui/dom 1.8.0", "@floating-ui/react 0.27.20",
			"@floating-ui/react-dom 2.1.9", "@floating-ui/utils 0.2.12", "react 19.3.1", "react-dom 19.3.1",
			"scheduler 0.28.0", "tabbable 6.5.0", "@tiptap/core 3.32.3", "dompurify 3.5.1");
		assertEquals(expected, versionNames());
		assertEquals(expected, bom().getComponents().stream()
			.map(component -> component.getName() + " " + component.getVersion())
			.collect(Collectors.toList()));
	}

	/** Different versions of a package stay separate entries. */
	@Test
	public void testDifferentVersions() throws Exception {
		addModule("react-module", REACT_LIST);
		addModule("other-module", sample(REACT_LIST).replace("19.3.1", "18.3.1").getBytes(StandardCharsets.UTF_8));

		_mojo.execute();

		assertTrue(versionNames().containsAll(List.of("react 19.3.1", "react 18.3.1")));
		assertEquals(1, versionNames().stream().filter("tabbable 6.5.0"::equals).count());
	}

	/** An NPM package is described with the properties the version display uses. */
	@Test
	public void testPackageData() throws Exception {
		addModule("react-module", REACT_LIST);
		addModule("editor-module", EDITOR_LIST);

		_mojo.execute();

		JsonObject scoped = dependency("@floating-ui/react");
		assertEquals("@floating-ui", string(scoped, VersionInfoWriter.GROUP_ID));
		assertEquals("react", string(scoped, VersionInfoWriter.ARTIFACT_ID));
		assertEquals("Floating UI for React", string(scoped, VersionInfoWriter.DESCRIPTION));
		assertEquals("https://floating-ui.com/docs/react", string(scoped, VersionInfoWriter.URL));
		assertEquals("atomiks", organization(scoped));
		assertEquals(List.of("MIT"), licenses(scoped));

		JsonObject react = dependency("react");
		assertEquals("npm", string(react, VersionInfoWriter.GROUP_ID));
		assertEquals("The type of the package must not be displayed as organization.", "", organization(react));

		assertFalse("The scope is displayed as organization.",
			dependency("@tiptap/core").has(VersionInfoWriter.ORGANIZATION));
		assertEquals(List.of("(MPL-2.0 OR Apache-2.0)"), licenses(dependency("dompurify")));
	}

	/** A module may be a classes directory, and the application may ship packages itself. */
	@Test
	public void testClassesDirectories() throws Exception {
		Path module = _tmp.newFolder("module-classes").toPath();
		writeList(module, sample(REACT_LIST));
		addArtifact("react-module", Artifact.SCOPE_COMPILE, module.toFile());
		writeList(_classes, sample(EDITOR_LIST));

		_mojo.execute();

		assertTrue(versionNames().containsAll(List.of("react 19.3.1", "dompurify 3.5.1")));
	}

	/** Neither a dependency of an excluded scope nor the packages it ships are contained. */
	@Test
	public void testExcludedScope() throws Exception {
		addModule("editor-module", EDITOR_LIST);
		addArtifact("react-module", TEST_SCOPE, jar("react-module", sample(REACT_LIST).getBytes(StandardCharsets.UTF_8)));

		_mojo.execute();

		assertFalse(versionNames().contains("react-module 2.0.0"));
		assertFalse(versionNames().contains("react 19.3.1"));
		assertEquals(versionNames().size(), bom().getComponents().size());
	}

	/** The bill of materials of the build of a third-party library contributes nothing. */
	@Test
	public void testForeignBom() throws Exception {
		addArtifact("foreign-library", Artifact.SCOPE_COMPILE,
			jar("foreign-library", "META-INF/sbom/application.cdx.json", "{}".getBytes(StandardCharsets.UTF_8)));
		addArtifact("other-library", Artifact.SCOPE_COMPILE, jar("other-library",
			"META-INF/sbom/application.cdx.json", sample(REACT_LIST).getBytes(StandardCharsets.UTF_8)));

		_mojo.execute();

		assertEquals(2, bom().getComponents().size());
	}

	/** The relations of the lists are taken over, a package of two modules has both as origin. */
	@Test
	public void testListDependencies() throws Exception {
		addModule("react-module", REACT_LIST);
		addModule("editor-module", EDITOR_LIST);
		// The application uses a package itself that is part of the other lists, too.
		writeList(_classes, sample(REACT_LIST));

		_mojo.execute();

		Map<String, List<String>> graph = dependencyGraph();
		List<String> reactPackages = List.of("react", "react-dom", "@floating-ui/react");
		assertEquals(reactPackages, graph.get("react-module"));
		assertEquals(List.of("react-module", "editor-module", "react", "react-dom", "@floating-ui/react"),
			graph.get("app"));
		assertEquals(List.of("react", "react-dom", "tabbable", "@floating-ui/react-dom", "@floating-ui/utils"),
			graph.get("@floating-ui/react"));
		assertEquals(List.of(), graph.get("react"));
		assertAllReachable();
	}

	/** Without relations, all libraries of a list are used directly by the module shipping it. */
	@Test
	public void testListWithoutDependencies() throws Exception {
		addModule("react-module", REACT_LIST);
		addModule("editor-module", EDITOR_LIST);

		_mojo.execute();

		Map<String, List<String>> graph = dependencyGraph();
		assertEquals(
			List.of("@floating-ui/core", "@floating-ui/dom", "@floating-ui/utils", "@tiptap/core", "dompurify"),
			graph.get("editor-module"));
		assertTrue("A shared package has the modules of both lists as origin.",
			graph.get("@floating-ui/react").contains("@floating-ui/utils"));
		assertEquals("Relations of the other list are kept.", List.of("@floating-ui/utils"),
			graph.get("@floating-ui/core"));
		assertAllReachable();
	}

	/** A dependency on a version that is not selected is one on the selected version. */
	@Test
	public void testMavenDependencies() throws Exception {
		addPlainModule("a");
		addPlainModule("b");
		addPlainModule("c");
		addArtifact("provided-module", Artifact.SCOPE_PROVIDED, jar("provided-module", null));
		_graph = node("app", APP_VERSION,
			node("a", "2.0.0", node("c", "1.0.0")),
			node("provided-module", "2.0.0", node("c", "2.0.0", node("b", "2.0.0"))),
			node("b", "2.0.0", node("c", "2.0.0"), node("not-contained", "1.0.0")));

		_mojo.execute();

		Map<String, List<String>> graph = dependencyGraph();
		assertEquals(Map.of("app", List.of("a", "b"), "a", List.of("c"), "b", List.of("c"), "c", List.of("b")), graph);
		assertEquals("pkg:maven/test.group/c@2.0.0?type=jar", component(bom(), "c").getPurl());
		assertAllReachable();
		assertEquals(List.of(), _warnings);
	}

	/** A library the dependency graph does not know is reported and stays reachable. */
	@Test
	public void testUnknownOrigin() throws Exception {
		addPlainModule("a");
		_graph = node("app", APP_VERSION);

		_mojo.execute();

		assertEquals(List.of("a"), dependencyGraph().get("app"));
		assertEquals(1, _warnings.size());
	}

	/** The names of the direct dependencies by the name of the component, in the order of the file. */
	private Map<String, List<String>> dependencyGraph() throws IOException {
		Bom bom = bom();
		Map<String, String> names = new LinkedHashMap<>();
		Component application = bom.getMetadata().getComponent();
		names.put(application.getBomRef(), application.getName());
		bom.getComponents().forEach(component -> names.put(component.getBomRef(), component.getName()));

		Map<String, List<String>> result = new LinkedHashMap<>();
		for (Dependency dependency : bom.getDependencies()) {
			List<String> targets = new ArrayList<>();
			if (dependency.getDependencies() != null) {
				for (Dependency target : dependency.getDependencies()) {
					assertTrue(target.getRef(), names.containsKey(target.getRef()));
					targets.add(names.get(target.getRef()));
				}
			}
			assertNull(result.put(names.get(dependency.getRef()), targets));
		}
		assertEquals(new ArrayList<>(names.values()), new ArrayList<>(result.keySet()));
		return result;
	}

	private void assertAllReachable() throws IOException {
		Map<String, List<String>> graph = dependencyGraph();
		Set<String> reached = new LinkedHashSet<>();
		List<String> pending = new ArrayList<>(List.of("app"));
		while (!pending.isEmpty()) {
			String name = pending.remove(0);
			if (reached.add(name)) {
				pending.addAll(graph.get(name));
			}
		}
		assertEquals(graph.keySet().size(), reached.size());
	}

	/** A list that is no JSON fails the build, naming the jar and the entry. */
	@Test
	public void testMalformedList() throws Exception {
		assertInvalid("{ \"bomFormat\": ");
	}

	/** A list that does not conform to the schema fails the build, naming the jar and the entry. */
	@Test
	public void testInvalidList() throws Exception {
		assertInvalid(sample(REACT_LIST).replace("\"type\": \"library\"", "\"type\": \"unknown\""));
	}

	/** A JSON file that is no CycloneDX document fails the build, naming the jar and the entry. */
	@Test
	public void testOtherJson() throws Exception {
		assertInvalid("{}");
	}

	private void assertInvalid(String list) throws Exception {
		addModule("broken-module", list.getBytes(StandardCharsets.UTF_8));
		MojoExecutionException failure = assertThrows(MojoExecutionException.class, () -> _mojo.execute());
		String message = failure.getMessage();
		assertTrue(message, message.contains("broken-module.jar!/META-INF/tl-libraries/packages.cdx.json"));
		assertFalse("Nothing written.", _versionFile.exists());
	}

	/**
	 * What could not be determined about a library is part of the bill of materials, and displayed as
	 * unknown.
	 */
	@Test
	public void testUndetermined() throws Exception {
		String reason = "The file has no header.";
		String property = "\"properties\": [{ \"name\": \"" + Library.UNDETERMINED_PROPERTY + "\", \"value\": \""
			+ reason + "\" }]";
		addModule("my-module", ("{ \"bomFormat\": \"CycloneDX\", \"specVersion\": \"1.7\", \"version\": 1, \"components\": ["
			+ "{ \"type\": \"library\", \"name\": \"script\", " + property + " },"
			+ "{ \"type\": \"library\", \"name\": \"My Class\", \"version\": \"1.0\", "
			+ "\"purl\": \"pkg:maven/my.group/lib@1.0#my/MyClass.java\", "
			+ "\"licenses\": [{ \"expression\": \"GPL-2.0-only WITH Classpath-exception-2.0\" }], " + property + " }"
			+ "] }").getBytes(StandardCharsets.UTF_8));

		_mojo.execute();

		for (String name : List.of("script", "My Class")) {
			org.cyclonedx.model.Property written = component(bom(), name).getProperties().get(0);
			assertEquals(Library.UNDETERMINED_PROPERTY, written.getName());
			assertEquals(reason, written.getValue());
		}
		assertAllReachable();

		JsonObject script = dependency("script");
		assertEquals(VersionInfoWriter.UNKNOWN, string(script, VersionInfoWriter.VERSION));
		assertEquals(List.of(VersionInfoWriter.UNKNOWN), licenses(script));
		JsonObject license = script.getAsJsonArray(VersionInfoWriter.LICENSES).get(0).getAsJsonObject();
		assertEquals(reason, string(license, VersionInfoWriter.COMMENTS));

		JsonObject source = dependency("My Class");
		assertEquals("lib", string(source, VersionInfoWriter.ARTIFACT_ID));
		assertEquals("1.0", string(source, VersionInfoWriter.VERSION));
		assertEquals(List.of("GPL-2.0-only WITH Classpath-exception-2.0"), licenses(source));
	}

	/** License corrections by name and by version are applied to both files. */
	@Test
	public void testLicenseCorrections() throws Exception {
		addModule("react-module", REACT_LIST);
		File corrections = _tmp.newFile("corrections.xml");
		Files.writeString(corrections.toPath(), """
			<license-corrections>
				<library purl="pkg:npm/%40floating-ui/react"><license id="BSD-3-Clause"/></library>
				<library purl="pkg:npm/react@19.3.1"><license name="My License" url="https://example.com/"/></library>
				<library purl="pkg:npm/react-dom@1.0.0"><license id="ISC"/></library>
				<library purl="pkg:maven/test.group/react-module"><license id="EPL-2.0"/></library>
			</license-corrections>
			""");
		set("licenseCorrections", corrections);

		_mojo.execute();

		assertEquals(List.of("BSD-3-Clause"), licenses(dependency("@floating-ui/react")));
		assertEquals(List.of("My License"), licenses(dependency("react")));
		assertEquals(List.of("MIT"), licenses(dependency("react-dom")));
		assertEquals(List.of("EPL-2.0"), licenses(dependency("react-module")));

		Bom bom = bom();
		assertEquals("BSD-3-Clause", license(component(bom, "@floating-ui/react")).getId());
		assertEquals("My License", license(component(bom, "react")).getName());
		assertEquals("https://example.com/", license(component(bom, "react")).getUrl());
		assertEquals("MIT", license(component(bom, "react-dom")).getId());
		assertEquals("EPL-2.0", license(component(bom, "react-module")).getId());

		assertEquals("Only the unused correction of the application is reported.", 1, _warnings.size());
		assertTrue(_warnings.get(0), _warnings.get(0).contains("pkg:npm/react-dom@1.0.0"));
	}

	/** The written version information describes the application and its Maven dependencies. */
	@Test
	public void testVersionInfo() throws Exception {
		addPlainModule("some-module");
		addArtifact("unknown-module", Artifact.SCOPE_RUNTIME, jar("unknown-module", null));

		_mojo.execute();

		JsonObject info = versionInfo();
		assertEquals("app", string(info, VersionInfoWriter.ARTIFACT_ID));
		assertEquals(APP_VERSION, string(info, VersionInfoWriter.VERSION));
		assertEquals("build-1", string(info, VersionInfoWriter.BUILD_QUALIFIER));
		assertEquals(List.of("AGPL-3.0-only"), licenses(info));

		JsonObject module = dependency("some-module");
		assertEquals(GROUP, string(module, VersionInfoWriter.GROUP_ID));
		assertEquals("Test Organization", organization(module));
		assertEquals("Normalized to the SPDX identifier.", List.of("Apache-2.0"), licenses(module));
		JsonObject license = module.getAsJsonArray(VersionInfoWriter.LICENSES).get(0).getAsJsonObject();
		assertEquals("http://www.apache.org/licenses/LICENSE-2.0.txt", string(license, VersionInfoWriter.URL));
		assertEquals("A comment.", string(license, VersionInfoWriter.COMMENTS));

		JsonObject unknown = versionInfo().getAsJsonArray(VersionInfoWriter.DEPENDENCIES).get(1).getAsJsonObject();
		assertEquals("unknown-module", string(unknown, VersionInfoWriter.ARTIFACT_ID));
		assertFalse(unknown.has(VersionInfoWriter.LICENSES));
	}

	/** The software bill of materials is valid, and the same input gives the same output. */
	@Test
	public void testBom() throws Exception {
		addModule("react-module", REACT_LIST);

		_mojo.execute();
		Bom bom = bom();
		byte[] first = Files.readAllBytes(bomFile());

		Component application = bom.getMetadata().getComponent();
		assertEquals(Component.Type.APPLICATION, application.getType());
		assertEquals("pkg:maven/test.group/app@1.0.0", application.getPurl());
		assertNull(bom.getMetadata().getTimestamp());

		Component module = component(bom, "react-module");
		assertEquals("pkg:maven/test.group/react-module@2.0.0?type=jar", module.getPurl());
		assertEquals("SHA-256", module.getHashes().get(0).getAlgorithm());
		assertEquals("Apache-2.0", license(module).getId());
		assertEquals("pkg:npm/%40floating-ui/react@0.27.20", component(bom, "@floating-ui/react").getPurl());

		_mojo.execute();
		assertArrayEquals(first, Files.readAllBytes(bomFile()));

		set("outputTimestamp", "2026-01-02T03:04:05Z");
		_mojo.execute();
		assertEquals("2026-01-02T03:04:05Z", bom().getMetadata().getTimestamp().toInstant().toString());
	}

	/** Adds a module without list of shipped libraries. */
	private void addPlainModule(String artifactId) throws IOException {
		addModule(artifactId, (byte[]) null);
	}

	private void addModule(String artifactId, String listName) throws IOException {
		addModule(artifactId, sample(listName).getBytes(StandardCharsets.UTF_8));
	}

	private void addModule(String artifactId, byte[] list) throws IOException {
		License license =
			license("The Apache Software License, Version 2.0", "http://www.apache.org/licenses/LICENSE-2.0.txt");
		license.setComments("A comment.");
		_models.put(artifactId, model(artifactId, "2.0.0", license));
		addArtifact(artifactId, Artifact.SCOPE_COMPILE, jar(artifactId, list));
	}

	private void addArtifact(String artifactId, String scope, File file) {
		DefaultArtifact artifact =
			new DefaultArtifact(GROUP, artifactId, "2.0.0", scope, "jar", null, new DefaultArtifactHandler("jar"));
		artifact.setFile(file);
		_artifacts.add(artifact);
	}

	private static Model model(String artifactId, String version, License license) {
		Model result = new Model();
		result.setGroupId(GROUP);
		result.setArtifactId(artifactId);
		result.setVersion(version);
		result.setName(artifactId);
		Organization organization = new Organization();
		organization.setName("Test Organization");
		result.setOrganization(organization);
		result.addLicense(license);
		return result;
	}

	private static License license(String name, String url) {
		License result = new License();
		result.setName(name);
		result.setUrl(url);
		return result;
	}

	private File jar(String artifactId, byte[] list) throws IOException {
		return jar(artifactId, SbomReader.SBOM_FOLDER + "packages" + SbomReader.SBOM_SUFFIX, list);
	}

	private File jar(String artifactId, String entry, byte[] list) throws IOException {
		File result = new File(_tmp.getRoot(), artifactId + ".jar");
		try (OutputStream out = Files.newOutputStream(result.toPath()); ZipOutputStream zip = new ZipOutputStream(out)) {
			zip.putNextEntry(new ZipEntry("content.txt"));
			if (list != null) {
				zip.putNextEntry(new ZipEntry(entry));
				zip.write(list);
			}
		}
		return result;
	}

	private static void writeList(Path classes, String list) throws IOException {
		Path folder = Files.createDirectories(classes.resolve(SbomReader.SBOM_FOLDER));
		Files.writeString(folder.resolve("packages" + SbomReader.SBOM_SUFFIX), list);
	}

	private static String sample(String name) throws IOException {
		String resource = TestCreateVersionInfo.class.getSimpleName() + "-" + name + SbomReader.SBOM_SUFFIX;
		try (InputStream in = TestCreateVersionInfo.class.getResourceAsStream(resource)) {
			return new String(in.readAllBytes(), StandardCharsets.UTF_8);
		}
	}

	private Path bomFile() {
		return _versionFile.toPath().resolveSibling(CreateVersionInfo.SBOM_FILE_NAME);
	}

	/** Reads the written document, which includes the validation against the schema. */
	private Bom bom() throws IOException {
		return new SbomReader().read(Files.readAllBytes(bomFile()), bomFile().toString());
	}

	private static Component component(Bom bom, String name) {
		return bom.getComponents().stream().filter(component -> name.equals(component.getName())).findFirst().get();
	}

	private static org.cyclonedx.model.License license(Component component) {
		return component.getLicenses().getItems().get(0).getLicense();
	}

	private JsonObject versionInfo() throws IOException {
		try (Reader in = Files.newBufferedReader(_versionFile.toPath())) {
			return JsonParser.parseReader(in).getAsJsonObject();
		}
	}

	private List<JsonObject> dependencies() throws IOException {
		List<JsonObject> result = new ArrayList<>();
		for (JsonElement dependency : versionInfo().getAsJsonArray(VersionInfoWriter.DEPENDENCIES)) {
			result.add(dependency.getAsJsonObject());
		}
		return result;
	}

	private JsonObject dependency(String name) throws IOException {
		return dependencies().stream()
			.filter(dependency -> name.equals(string(dependency, VersionInfoWriter.NAME)))
			.findFirst()
			.get();
	}

	private List<String> versionNames() throws IOException {
		return dependencies().stream()
			.map(info -> string(info, VersionInfoWriter.NAME) + " " + string(info, VersionInfoWriter.VERSION))
			.collect(Collectors.toList());
	}

	private static String string(JsonObject object, String property) {
		JsonElement value = object.get(property);
		return value == null ? null : value.getAsString();
	}

	private static String organization(JsonObject info) {
		return string(info.getAsJsonObject(VersionInfoWriter.ORGANIZATION), VersionInfoWriter.NAME);
	}

	private static List<String> licenses(JsonObject info) {
		List<String> result = new ArrayList<>();
		for (JsonElement license : info.getAsJsonArray(VersionInfoWriter.LICENSES)) {
			result.add(string(license.getAsJsonObject(), VersionInfoWriter.NAME));
		}
		return result;
	}

	private void set(String parameter, Object value) throws ReflectiveOperationException {
		Field field = CreateVersionInfo.class.getDeclaredField(parameter);
		field.setAccessible(true);
		field.set(_mojo, value);
	}

}
