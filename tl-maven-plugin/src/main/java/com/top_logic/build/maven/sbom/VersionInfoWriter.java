/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.build.maven.sbom;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.apache.maven.model.Contributor;
import org.apache.maven.model.Model;
import org.apache.maven.model.Organization;
import org.cyclonedx.model.Component;
import org.cyclonedx.model.ExternalReference;
import org.cyclonedx.model.License;
import org.cyclonedx.model.LicenseChoice;
import org.cyclonedx.model.LicenseItem;
import org.cyclonedx.model.OrganizationalContact;
import org.cyclonedx.model.OrganizationalEntity;
import org.cyclonedx.model.Property;

import com.github.packageurl.PackageURL;
import com.google.gson.stream.JsonWriter;

/**
 * Writer of the version and dependency information an application displays.
 *
 * <p>
 * The format is the message <code>VersionInfo</code> of the module <code>tl-basic</code>.
 * </p>
 *
 * <p>
 * A library without Maven project model is written as follows: {@link #GROUP_ID} is its namespace (the
 * scope of an NPM package, e.g. <code>@floating-ui</code>), or the type of its package URL (e.g.
 * <code>npm</code>) if it has none. {@link #ARTIFACT_ID} is the name without namespace, {@link #NAME}
 * the full name (e.g. <code>@floating-ui/react</code>).
 * </p>
 *
 * <p>
 * The missing version or license of a library with {@link Library#UNDETERMINED_PROPERTY} is written as
 * {@link #UNKNOWN}, so that the gap is visible wherever the libraries are displayed. The
 * {@link #COMMENTS} of the license give the reason.
 * </p>
 */
public class VersionInfoWriter {

	/** Group identifier of a module. */
	public static final String GROUP_ID = "groupId";

	/** Artifact identifier of a module. */
	public static final String ARTIFACT_ID = "artifactId";

	/** Version of a module. */
	public static final String VERSION = "version";

	/** Name of a module, organization, license or contributor. */
	public static final String NAME = "name";

	/** Description of a module. */
	public static final String DESCRIPTION = "description";

	/** Address of a module, organization, license or contributor. */
	public static final String URL = "url";

	/** Year of the first release of a module. */
	public static final String INCEPTION_YEAR = "inceptionYear";

	/** Identification of the build of the application. */
	public static final String BUILD_QUALIFIER = "buildQualifier";

	/** Organization of a module or contributor. */
	public static final String ORGANIZATION = "organization";

	/** Address of the organization of a contributor. */
	public static final String ORGANIZATION_URL = "organizationUrl";

	/** Licenses of a module. */
	public static final String LICENSES = "licenses";

	/** Comments on a license. */
	public static final String COMMENTS = "comments";

	/** Contributors of a module. */
	public static final String CONTRIBUTORS = "contributors";

	/** Developers of a module. */
	public static final String DEVELOPERS = "developers";

	/** E-mail address of a contributor. */
	public static final String EMAIL = "email";

	/** Libraries of the application. */
	public static final String DEPENDENCIES = "dependencies";

	/** {@link #VERSION} or name of a license that cannot be determined. */
	public static final String UNKNOWN = "unknown";

	/** Prefix of the address of a Git repository that is accessed with the protocol following it. */
	private static final String GIT_PROTOCOL_PREFIX = "git+";

	/**
	 * Writes the version information to the given file.
	 *
	 * @param buildQualifier
	 *        Identification of the build, <code>null</code> for none.
	 * @param libraries
	 *        The application with its {@link Library#getModel() model}, and its libraries.
	 */
	public void write(File file, String buildQualifier, LibraryCollection libraries) throws IOException {
		try (JsonWriter json =
			new JsonWriter(new OutputStreamWriter(new FileOutputStream(file), StandardCharsets.UTF_8))) {
			json.setIndent("\t");
			json.beginObject();
			writeContents(json, libraries.getApplication());
			writeString(json, BUILD_QUALIFIER, buildQualifier);
			if (!libraries.getLibraries().isEmpty()) {
				json.name(DEPENDENCIES);
				json.beginArray();
				for (Library library : libraries.getLibraries()) {
					json.beginObject();
					writeContents(json, library);
					json.endObject();
				}
				json.endArray();
			}
			json.endObject();
		}
	}

	private void writeContents(JsonWriter json, Library library) throws IOException {
		Model model = library.getModel();
		if (model == null) {
			writeComponent(json, library.getComponent());
		} else {
			writeModel(json, model, library.getComponent().getLicenses());
		}
	}

	private void writeModel(JsonWriter json, Model model, LicenseChoice licenses) throws IOException {
		writeString(json, GROUP_ID, model.getGroupId());
		writeString(json, ARTIFACT_ID, model.getArtifactId());
		writeString(json, VERSION, model.getVersion());
		writeString(json, NAME, model.getName());
		writeString(json, DESCRIPTION, model.getDescription());
		writeString(json, URL, model.getUrl());
		writeString(json, INCEPTION_YEAR, model.getInceptionYear());
		Organization organization = model.getOrganization();
		if (organization != null) {
			writeOrganization(json, organization.getName(), organization.getUrl());
		}
		writeLicenses(json, licenses);
		writeContributors(json, CONTRIBUTORS, model.getContributors());
		writeContributors(json, DEVELOPERS, model.getDevelopers());
	}

	private void writeComponent(JsonWriter json, Component component) throws IOException {
		PackageURL purl = PackageUrls.parse(component.getPurl());
		if (purl != null && PackageURL.StandardTypes.MAVEN.equals(purl.getType())) {
			writeString(json, GROUP_ID, purl.getNamespace());
			writeString(json, ARTIFACT_ID, purl.getName());
			writeString(json, VERSION, version(component));
			if (!Library.isBlank(purl.getSubpath())) {
				// Not the artifact itself, but a part of it.
				writeString(json, NAME, component.getName());
			}
		} else {
			writeLibraryName(json, component, purl);
		}
		writeString(json, DESCRIPTION, component.getDescription());
		writeString(json, URL, homepage(component));
		writeManufacturer(json, component);
		writeLicenses(json, licenses(component));
	}

	private static String version(Component component) {
		String version = component.getVersion();
		return Library.isBlank(version) && Library.getUndetermined(component) != null ? UNKNOWN : version;
	}

	private static LicenseChoice licenses(Component component) {
		LicenseChoice licenses = component.getLicenses();
		String undetermined = Library.getUndetermined(component);
		if (undetermined == null || Library.hasLicense(component)) {
			return licenses;
		}
		Property reason = new Property();
		reason.setName(Library.LICENSE_COMMENTS_PROPERTY);
		reason.setValue(undetermined);
		License unknown = new License();
		unknown.setName(UNKNOWN);
		unknown.addProperty(reason);
		LicenseChoice result = new LicenseChoice();
		result.addLicense(unknown);
		return result;
	}

	private void writeLibraryName(JsonWriter json, Component component, PackageURL purl) throws IOException {
		String namespace = purl != null ? purl.getNamespace() : component.getGroup();
		String localName = purl != null ? purl.getName() : component.getName();
		String group = !Library.isBlank(namespace) ? namespace : purl != null ? purl.getType() : null;

		writeString(json, GROUP_ID, group);
		writeString(json, ARTIFACT_ID, localName);
		writeString(json, VERSION, version(component));
		writeString(json, NAME, fullName(component));
	}

	/**
	 * The name of the given library with its group, which is part of the name in some lists.
	 */
	private static String fullName(Component component) {
		String group = component.getGroup();
		String name = component.getName();
		if (Library.isBlank(group) || name.startsWith(group + "/")) {
			return name;
		}
		return group + "/" + name;
	}

	private static String homepage(Component component) {
		String website = reference(component, ExternalReference.Type.WEBSITE);
		if (website != null) {
			return website;
		}
		String repository = reference(component, ExternalReference.Type.VCS);
		if (repository != null && repository.startsWith(GIT_PROTOCOL_PREFIX)) {
			return repository.substring(GIT_PROTOCOL_PREFIX.length());
		}
		return repository;
	}

	private static String reference(Component component, ExternalReference.Type type) {
		List<ExternalReference> references = component.getExternalReferences();
		if (references == null) {
			return null;
		}
		return references.stream()
			.filter(reference -> reference.getType() == type)
			.map(ExternalReference::getUrl)
			.filter(url -> !Library.isBlank(url))
			.findFirst()
			.orElse(null);
	}

	private void writeManufacturer(JsonWriter json, Component component) throws IOException {
		for (OrganizationalEntity entity : new OrganizationalEntity[] { component.getManufacturer(),
			component.getSupplier() }) {
			if (entity != null && !Library.isBlank(entity.getName())) {
				List<String> urls = entity.getUrls();
				writeOrganization(json, entity.getName(), urls == null || urls.isEmpty() ? null : urls.get(0));
				return;
			}
		}

		String name = Stream.of(component.getPublisher(), component.getAuthor(), authors(component))
			.filter(value -> !Library.isBlank(value))
			.findFirst()
			.orElse(null);
		if (name != null) {
			writeOrganization(json, name, null);
		} else if (Library.isBlank(namespace(component))) {
			// Without an organization, the group identifier is displayed as such. The type of a
			// package URL is none.
			writeOrganization(json, "", null);
		}
	}

	private static String namespace(Component component) {
		PackageURL purl = PackageUrls.parse(component.getPurl());
		return purl != null ? purl.getNamespace() : component.getGroup();
	}

	private static String authors(Component component) {
		List<OrganizationalContact> authors = component.getAuthors();
		if (authors == null) {
			return null;
		}
		return authors.stream()
			.map(OrganizationalContact::getName)
			.filter(Objects::nonNull)
			.collect(Collectors.joining(", "));
	}

	private void writeLicenses(JsonWriter json, LicenseChoice licenses) throws IOException {
		if (licenses == null || licenses.getItems() == null || licenses.getItems().isEmpty()) {
			return;
		}
		json.name(LICENSES);
		json.beginArray();
		for (LicenseItem item : licenses.getItems()) {
			json.beginObject();
			License license = item.getLicense();
			if (license != null) {
				writeString(json, NAME, license.getId() != null ? license.getId() : license.getName());
				writeString(json, URL, license.getUrl());
				writeString(json, COMMENTS, comments(license));
			} else if (item.getExpression() != null) {
				writeString(json, NAME, item.getExpression().getValue());
			} else if (item.getExpressionDetailed() != null) {
				writeString(json, NAME, item.getExpressionDetailed().getExpression());
			}
			json.endObject();
		}
		json.endArray();
	}

	private static String comments(License license) {
		return Library.property(license.getProperties(), Library.LICENSE_COMMENTS_PROPERTY);
	}

	private void writeOrganization(JsonWriter json, String name, String url) throws IOException {
		json.name(ORGANIZATION);
		json.beginObject();
		writeString(json, NAME, name);
		writeString(json, URL, url);
		json.endObject();
	}

	private void writeContributors(JsonWriter json, String name, List<? extends Contributor> contributors)
			throws IOException {
		if (contributors.isEmpty()) {
			return;
		}
		json.name(name);
		json.beginArray();
		for (Contributor contributor : contributors) {
			json.beginObject();
			writeString(json, NAME, contributor.getName());
			writeString(json, EMAIL, contributor.getEmail());
			writeString(json, URL, contributor.getUrl());
			writeString(json, ORGANIZATION, contributor.getOrganization());
			writeString(json, ORGANIZATION_URL, contributor.getOrganizationUrl());
			json.endObject();
		}
		json.endArray();
	}

	private static void writeString(JsonWriter json, String name, String value) throws IOException {
		if (value != null) {
			json.name(name);
			json.value(value);
		}
	}

}
