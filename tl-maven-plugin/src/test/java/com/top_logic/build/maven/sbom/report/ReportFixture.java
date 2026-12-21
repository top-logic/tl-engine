/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.build.maven.sbom.report;

import java.io.IOException;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import org.apache.maven.model.Model;
import org.cyclonedx.model.Component;
import org.cyclonedx.model.License;
import org.cyclonedx.model.LicenseChoice;

import com.top_logic.build.maven.sbom.Library;
import com.top_logic.build.maven.sbom.LibraryCollection;

/**
 * Builder of {@link DependencyReport}s for tests.
 */
class ReportFixture {

	static final String GROUP = "test.group";

	static final String VERSION = "1.0.0";

	private final List<ProjectModule> _modules = new ArrayList<>();

	private final List<Usage> _usages = new ArrayList<>();

	private final Map<Component, LibraryKind> _kinds = new IdentityHashMap<>();

	Library module(String name, boolean delivered) {
		Library result = Library.ofModule(model(name));
		_modules.add(new ProjectModule(result, delivered, "Test"));
		return result;
	}

	static Model model(String name) {
		Model result = new Model();
		result.setGroupId(GROUP);
		result.setArtifactId(name);
		result.setVersion(VERSION);
		return result;
	}

	/** A Maven artifact of the group "lib". */
	static Library library(String name, String version, String license) {
		return library(name, version, license, "pkg:maven/lib/" + name + "@" + version + "?type=jar");
	}

	static Library library(String name, String version, String license, String purl) {
		Component result = new Component();
		result.setType(Component.Type.LIBRARY);
		result.setName(name);
		result.setVersion(version);
		result.setPurl(purl);
		if (license != null) {
			License item = new License();
			item.setName(license);
			LicenseChoice choice = new LicenseChoice();
			choice.addLicense(item);
			result.setLicenses(choice);
		}
		return Library.ofComponent(result);
	}

	void kind(Library library, LibraryKind kind) {
		_kinds.put(library.getComponent(), kind);
	}

	/** A usage with the given chains of dependencies, each one starting at the first element. */
	void usage(Area area, List<Library> modules, Library[]... chains) {
		LibraryCollection graph = new LibraryCollection(chains[0][0]);
		for (Library[] chain : chains) {
			for (int n = 1; n < chain.length; n++) {
				if (!graph.getLibraries().contains(chain[n])) {
					graph.addArtifact(chain[n]);
				}
				graph.addDependency(chain[n - 1], chain[n]);
			}
		}
		_usages.add(new Usage(area, graph, modules));
	}

	static Library[] chain(Library... libraries) {
		return libraries;
	}

	DependencyReport report() throws IOException {
		return new DependencyReport(() -> Library.ofApplication(model("root")), _modules, _usages, _kinds,
			LicenseCategories.load(null), List.of());
	}

}
