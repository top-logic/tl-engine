/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.build.maven.sbom;

import static org.junit.Assert.*;

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.apache.maven.artifact.Artifact;
import org.apache.maven.artifact.DefaultArtifact;
import org.apache.maven.artifact.handler.DefaultArtifactHandler;
import org.apache.maven.execution.DefaultMavenExecutionRequest;
import org.apache.maven.execution.DefaultMavenExecutionResult;
import org.apache.maven.execution.MavenSession;
import org.apache.maven.model.License;
import org.apache.maven.model.Model;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugin.logging.SystemStreamLog;
import org.apache.maven.project.MavenProject;
import org.apache.maven.project.ProjectBuilder;
import org.apache.maven.project.ProjectBuildingResult;
import org.cyclonedx.model.Component;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/**
 * Test case for {@link CreateGwtLibraryList}.
 */
public class TestCreateGwtLibraryList {

	private static final String GROUP = "my.group";

	private static final String RUNTIME_GROUP = "org.runtime";

	/** Directory of the test module. */
	@Rule
	public final TemporaryFolder _folder = new TemporaryFolder();

	private final Set<Artifact> _artifacts = new LinkedHashSet<>();

	private final List<String> _warnings = new ArrayList<>();

	private CreateGwtLibraryList _mojo;

	private Path _symbolMaps;

	private Path _classes;

	@Before
	public void setUp() throws Exception {
		Path target = _folder.getRoot().toPath().resolve("target");
		_symbolMaps = Files.createDirectories(target.resolve("gwt/deploy/MyClient/symbolMaps"));
		_classes = target.resolve("classes");

		Path sources = _folder.newFolder("src").toPath();
		Files.createDirectories(sources.resolve("my/client"));
		Files.createFile(sources.resolve("my/client/Main.java"));

		Model model = model(GROUP, "my-client", "1.0");
		MavenProject project = new MavenProject(model);
		project.addCompileSourceRoot(sources.toString());
		project.setArtifacts(_artifacts);

		_mojo = new CreateGwtLibraryList();
		_mojo.setLog(new SystemStreamLog() {
			@Override
			public void warn(CharSequence content) {
				_warnings.add(content.toString());
			}
		});
		set("project", project);
		set("session", session());
		set("pomRemoteRepositories", List.of());
		set("mavenProjectBuilder", projectBuilder());
		set("deployDirectory", target.resolve("gwt/deploy").toFile());
		set("outputDirectory", _classes.toFile());

		add(RUNTIME_GROUP, "runtime", "2.0", null, Artifact.SCOPE_PROVIDED, "emul/java/util/List.java", "emul/Unused.java");
		add(RUNTIME_GROUP, "declarations", "3.0", null, Artifact.SCOPE_COMPILE, "dom/Element.java");
		add(RUNTIME_GROUP, "unused", "4.0", null, Artifact.SCOPE_COMPILE, "other/Other.java");
		add(RUNTIME_GROUP, "api", "5.0", "sources", Artifact.SCOPE_PROVIDED, "api/Api.java");
		add(RUNTIME_GROUP, "api", "5.0", null, Artifact.SCOPE_COMPILE, "api/Api.class");
		add(GROUP, "my-shared", "1.0", null, Artifact.SCOPE_COMPILE, "my/shared/Shared.java");
	}

	/** Only libraries with code in some script are listed, with their version and license. */
	@Test
	public void testContainedLibraries() throws Exception {
		symbolMap("A", symbol("emul/java/util/List.java", 0), symbol("dom/Element.java", -1),
			symbol("my/client/Main.java", 0), symbol("my/shared/Shared.java", 0));
		symbolMap("B", symbol("api/Api.java", 1), symbol("gen/my/client/Generated.java", 0), symbol("Unknown", 0));

		_mojo.execute();

		LibraryList list = readList();
		assertEquals(LibraryList.Origin.MAVEN, list.getOrigin());
		assertEquals(List.of("pkg:maven/org.runtime/runtime@2.0?type=jar", "pkg:maven/org.runtime/api@5.0?type=jar"),
			list.getComponents().stream().map(Component::getPurl).collect(Collectors.toList()));
		assertEquals("MIT", list.getComponents().get(0).getLicenses().getItems().get(0).getLicense().getName());
		assertEquals(List.of(), _warnings);
	}

	/** The same scripts result in the same list. */
	@Test
	public void testStable() throws Exception {
		symbolMap("A", symbol("emul/java/util/List.java", 0));
		_mojo.execute();
		String first = Files.readString(list());
		_mojo.execute();
		assertEquals(first, Files.readString(list()));
		assertFalse(first, first.contains("timestamp"));
	}

	/** A module without libraries in its scripts has no list, also if a previous build has written one. */
	@Test
	public void testNoLibraries() throws Exception {
		symbolMap("A", symbol("emul/java/util/List.java", 0));
		_mojo.execute();
		assertTrue(Files.exists(list()));

		symbolMap("A", symbol("my/client/Main.java", 0));
		_mojo.execute();
		assertFalse(Files.exists(list()));
	}

	/** Code of unknown origin is reported. */
	@Test
	public void testUnknownOrigin() throws Exception {
		symbolMap("A", symbol("foreign/Foreign.java", 0));
		_mojo.execute();
		assertEquals(1, _warnings.size());
		assertTrue(_warnings.get(0), _warnings.get(0).contains("foreign/Foreign.java"));
	}

	/** Without compilation, the list cannot be created. */
	@Test
	public void testNotCompiled() throws Exception {
		assertThrows(MojoExecutionException.class, () -> _mojo.execute());

		set("skip", true);
		_mojo.execute();
		assertFalse(Files.exists(list()));
	}

	/** A symbol map in an unexpected format is rejected. */
	@Test
	public void testInvalidSymbolMap() throws Exception {
		symbolMap("A", "a,b,c");
		String message = assertThrows(MojoExecutionException.class, () -> _mojo.execute()).getMessage();
		assertTrue(message, message.contains("A.symbolMap"));
	}

	private Path list() {
		return _classes.resolve(SbomReader.SBOM_FOLDER).resolve(CreateGwtLibraryList.LIST_NAME + SbomReader.SBOM_SUFFIX);
	}

	private LibraryList readList() throws IOException {
		List<LibraryList> lists = new SbomReader().readModule(_classes.toFile());
		assertEquals(1, lists.size());
		return lists.get(0);
	}

	private void symbolMap(String name, String... lines) throws IOException {
		Files.writeString(_symbolMaps.resolve(name + GwtSymbolMaps.SUFFIX),
			"# { 0 }\n# jsName, jsniIdent, className, memberName, sourceUri, sourceLine, fragmentNumber\n"
				+ String.join("\n", lines) + "\n");
	}

	private static String symbol(String source, int fragment) {
		return "a,my.Type::foo(Lmy/Type;I)V,my.Type,foo," + source + ",42," + fragment;
	}

	private void add(String group, String name, String version, String classifier, String scope, String... entries)
			throws IOException {
		File file = _folder.newFile(name + "-" + classifier + ".jar");
		try (OutputStream out = Files.newOutputStream(file.toPath()); ZipOutputStream zip = new ZipOutputStream(out)) {
			for (String entry : entries) {
				zip.putNextEntry(new ZipEntry(entry));
			}
		}
		DefaultArtifact artifact = new DefaultArtifact(group, name, version, scope, "jar", classifier,
			new DefaultArtifactHandler("jar"));
		artifact.setFile(file);
		_artifacts.add(artifact);
	}

	private static Model model(String group, String name, String version) {
		Model result = new Model();
		result.setGroupId(group);
		result.setArtifactId(name);
		result.setVersion(version);
		License license = new License();
		license.setName("MIT");
		result.addLicense(license);
		return result;
	}

	@SuppressWarnings("deprecation") // The only constructor that requires no container.
	private static MavenSession session() {
		return new MavenSession(null, null, new DefaultMavenExecutionRequest(), new DefaultMavenExecutionResult());
	}

	private static ProjectBuilder projectBuilder() {
		return (ProjectBuilder) Proxy.newProxyInstance(TestCreateGwtLibraryList.class.getClassLoader(),
			new Class<?>[] { ProjectBuilder.class }, (proxy, method, arguments) -> {
				Artifact artifact = (Artifact) arguments[0];
				MavenProject project =
					new MavenProject(model(artifact.getGroupId(), artifact.getArtifactId(), artifact.getVersion()));
				return Proxy.newProxyInstance(TestCreateGwtLibraryList.class.getClassLoader(),
					new Class<?>[] { ProjectBuildingResult.class }, (result, getter, none) -> project);
			});
	}

	private void set(String parameter, Object value) throws ReflectiveOperationException {
		Field field = CreateGwtLibraryList.class.getDeclaredField(parameter);
		field.setAccessible(true);
		field.set(_mojo, value);
	}

}
