/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.build.maven.sbom;

import static org.junit.Assert.*;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.apache.maven.execution.DefaultMavenExecutionRequest;
import org.apache.maven.execution.DefaultMavenExecutionResult;
import org.apache.maven.execution.MavenSession;
import org.apache.maven.model.Dependency;
import org.apache.maven.model.Model;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.project.MavenProject;
import org.eclipse.aether.RepositorySystem;
import org.eclipse.aether.resolution.ArtifactRequest;
import org.eclipse.aether.resolution.ArtifactResult;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/**
 * Test case for {@link CopyOverlayLibraryLists}.
 */
public class TestCopyOverlayLibraryLists {

	/** Directory of the test module. */
	@Rule
	public final TemporaryFolder _folder = new TemporaryFolder();

	private final List<String> _requests = new ArrayList<>();

	private final Model _model = new Model();

	private CopyOverlayLibraryLists _mojo;

	private File _client;

	private Path _lists;

	@Before
	public void setUp() throws Exception {
		_client = _folder.newFolder("client");
		Path classes = _folder.newFolder("classes").toPath();
		_lists = classes.resolve(SbomReader.SBOM_FOLDER);

		_mojo = new CopyOverlayLibraryLists();
		set("project", new MavenProject(_model));
		set("session", session());
		set("outputDirectory", classes.toFile());
		set("repositorySystem", Proxy.newProxyInstance(getClass().getClassLoader(),
			new Class<?>[] { RepositorySystem.class }, (proxy, method, arguments) -> {
				ArtifactRequest request = (ArtifactRequest) arguments[1];
				_requests.add(request.getArtifact().toString());
				return new ArtifactResult(request).setArtifact(request.getArtifact().setFile(_client));
			}));
	}

	/** The lists of an overlay are copied, those of other dependencies are not. */
	@Test
	public void testCopy() throws Exception {
		Path folder = Files.createDirectories(_client.toPath().resolve(SbomReader.SBOM_FOLDER));
		byte[] list = "{}".getBytes(StandardCharsets.UTF_8);
		Files.write(folder.resolve("gwt.cdx.json"), list);
		Files.write(folder.resolve("other.txt"), list);
		addDependency("my-lib", "jar", null);
		addDependency("my-client", "war", "web-fragment");

		_mojo.execute();

		assertEquals(List.of("my.group:my-client:jar:1.0"), _requests);
		assertEquals(List.of("my-client-gwt.cdx.json"), Arrays.asList(_lists.toFile().list()));
		assertArrayEquals(list, Files.readAllBytes(_lists.resolve("my-client-gwt.cdx.json")));
	}

	/** A module without overlays does not need the goal. */
	@Test
	public void testNoOverlay() {
		addDependency("my-lib", "jar", null);
		assertThrows(MojoExecutionException.class, () -> _mojo.execute());
	}

	private void addDependency(String name, String type, String classifier) {
		Dependency dependency = new Dependency();
		dependency.setGroupId("my.group");
		dependency.setArtifactId(name);
		dependency.setVersion("1.0");
		dependency.setType(type);
		dependency.setClassifier(classifier);
		_model.addDependency(dependency);
	}

	@SuppressWarnings("deprecation") // The only constructor that requires no container.
	private static MavenSession session() {
		return new MavenSession(null, null, new DefaultMavenExecutionRequest(), new DefaultMavenExecutionResult());
	}

	private void set(String parameter, Object value) throws ReflectiveOperationException {
		Field field = CopyOverlayLibraryLists.class.getDeclaredField(parameter);
		field.setAccessible(true);
		field.set(_mojo, value);
	}

}
