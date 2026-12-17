/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.build.maven.sbom;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.apache.maven.artifact.Artifact;
import org.apache.maven.model.Developer;
import org.apache.maven.model.License;
import org.apache.maven.model.Model;
import org.apache.maven.model.Organization;
import org.apache.maven.model.Scm;
import org.cyclonedx.model.Component;
import org.cyclonedx.model.ExternalReference;
import org.cyclonedx.model.Hash;
import org.cyclonedx.model.LicenseChoice;
import org.cyclonedx.model.OrganizationalContact;
import org.cyclonedx.model.OrganizationalEntity;
import org.cyclonedx.model.Property;
import org.cyclonedx.util.BomUtils;

import com.github.packageurl.PackageURL;

/**
 * A library an application consists of, or the application itself.
 *
 * <p>
 * The {@link #getComponent() CycloneDX component} describes every library. A library known to Maven
 * has its {@link #getModel() project model} in addition.
 * </p>
 */
public class Library {

	/** Name of the {@link Property} of a license holding the comments of the project model on it. */
	public static final String LICENSE_COMMENTS_PROPERTY = "toplogic:license:comments";

	/**
	 * Name of the {@link Property} of a component whose version, license or origin cannot be
	 * determined.
	 *
	 * <p>
	 * The value is a text saying what could not be determined, and why. Only a component with this
	 * property may lack a version, package URL or license in a hand-maintained list. The property is
	 * part of the bill of materials of an application.
	 * </p>
	 */
	public static final String UNDETERMINED_PROPERTY = "toplogic:undetermined";

	/** Prefix of the address of a Git repository that is accessed with the protocol following it. */
	private static final String GIT_PROTOCOL_PREFIX = "git+";

	/** Separator between a package URL and the path of a part of the package. */
	private static final String SUBPATH_SEPARATOR = "#";

	private final Component _component;

	private final Model _model;

	private Library(Component component, Model model) {
		_component = component;
		_model = model;
	}

	/**
	 * The library described by an entry of a list of shipped libraries.
	 */
	public static Library ofComponent(Component component) {
		return new Library(component, null);
	}

	/**
	 * The application with the given project model.
	 */
	public static Library ofApplication(Model model) {
		Component component = createComponent(Component.Type.APPLICATION, model.getGroupId(), model.getArtifactId(),
			model.getVersion(), PackageUrls.maven(model.getGroupId(), model.getArtifactId(), model.getVersion()));
		describe(component, model);
		return new Library(component, model);
	}

	/**
	 * The module with the given project model that is part of the project described.
	 */
	public static Library ofModule(Model model) {
		Component component = createComponent(Component.Type.LIBRARY, model.getGroupId(), model.getArtifactId(),
			model.getVersion(), PackageUrls.maven(model.getGroupId(), model.getArtifactId(), model.getVersion()));
		describe(component, model);
		return new Library(component, model);
	}

	/**
	 * The given Maven artifact.
	 *
	 * @param model
	 *        The project model of the artifact, <code>null</code> if it cannot be resolved.
	 */
	public static Library ofArtifact(Artifact artifact, Model model) throws IOException {
		Component component = createComponent(Component.Type.LIBRARY, artifact.getGroupId(), artifact.getArtifactId(),
			artifact.getBaseVersion(), PackageUrls.of(artifact));
		File file = artifact.getFile();
		if (file != null && file.isFile()) {
			component.setHashes(
				BomUtils.calculateHashes(file, SbomWriter.SPEC_VERSION, List.of(Hash.Algorithm.SHA_256)));
		}
		if (model != null) {
			describe(component, model);
		}
		return new Library(component, model);
	}

	private static Component createComponent(Component.Type type, String group, String name, String version,
			String purl) {
		Component result = new Component();
		result.setType(type);
		result.setGroup(group);
		result.setName(name);
		result.setVersion(version);
		result.setPurl(purl);
		return result;
	}

	private static void describe(Component component, Model model) {
		component.setDescription(model.getDescription());
		Organization organization = model.getOrganization();
		if (organization != null) {
			component.setPublisher(organization.getName());
		}
		if (isBlank(component.getPublisher())) {
			addAuthors(component, model);
		}
		addReference(component, ExternalReference.Type.WEBSITE, model.getUrl());
		Scm scm = model.getScm();
		if (scm != null) {
			addReference(component, ExternalReference.Type.VCS, scm.getUrl());
		}
		if (!model.getLicenses().isEmpty()) {
			LicenseChoice licenses = new LicenseChoice();
			for (License license : model.getLicenses()) {
				addLicense(licenses, license);
			}
			component.setLicenses(licenses);
		}
	}

	/**
	 * Names the developers of a library that names no organization.
	 */
	private static void addAuthors(Component component, Model model) {
		List<OrganizationalContact> authors = new ArrayList<>();
		for (Developer developer : model.getDevelopers()) {
			String name = isBlank(developer.getName()) ? developer.getOrganization() : developer.getName();
			if (!isBlank(name)) {
				OrganizationalContact author = new OrganizationalContact();
				author.setName(name.trim());
				authors.add(author);
			}
		}
		if (!authors.isEmpty()) {
			component.setAuthors(authors);
		}
	}

	private static void addReference(Component component, ExternalReference.Type type, String url) {
		if (isBlank(url) || !BomUtils.validateUriString(url.trim())) {
			return;
		}
		ExternalReference reference = new ExternalReference();
		reference.setType(type);
		reference.setUrl(url.trim());
		component.addExternalReference(reference);
	}

	private static void addLicense(LicenseChoice licenses, License license) {
		// A license needs a name, its address is the next best one.
		String name = isBlank(license.getName()) ? license.getUrl() : license.getName();
		if (isBlank(name)) {
			return;
		}
		org.cyclonedx.model.License result = new org.cyclonedx.model.License();
		result.setName(name.trim());
		if (!isBlank(license.getUrl())) {
			result.setUrl(license.getUrl().trim());
		}
		if (!isBlank(license.getComments())) {
			result.addProperty(new Property(LICENSE_COMMENTS_PROPERTY, license.getComments()));
		}
		licenses.addLicense(result);
	}

	/**
	 * Whether the given value is <code>null</code> or has no visible characters.
	 */
	public static boolean isBlank(String value) {
		return value == null || value.isBlank();
	}

	/**
	 * The description of this library in terms of CycloneDX.
	 */
	public Component getComponent() {
		return _component;
	}

	/**
	 * The Maven project model of this library, <code>null</code> if there is none.
	 */
	public Model getModel() {
		return _model;
	}

	/**
	 * The text identifying the library in its version: its package URL without qualifiers, or group,
	 * name and version of a library without package URL.
	 *
	 * <p>
	 * The subpath of a package URL is part of the text: several parts of the same package are separate
	 * libraries, e.g. single plugins taken from the repository of an editor.
	 * </p>
	 */
	public String getCoordinates() {
		PackageURL purl = PackageUrls.parse(_component.getPurl());
		if (purl != null) {
			String subpath = purl.getSubpath();
			return isBlank(subpath) ? purl.getCoordinates() : purl.getCoordinates() + SUBPATH_SEPARATOR + subpath;
		}
		return nonNull(_component.getGroup()) + "/" + _component.getName() + "@" + nonNull(_component.getVersion());
	}

	/**
	 * The identifier of the library that is unique within a bill of materials: its package URL, or the
	 * {@link #getCoordinates() coordinates} of a library without package URL.
	 */
	public String getReference() {
		String purl = _component.getPurl();
		return isBlank(purl) ? getCoordinates() : purl;
	}

	/**
	 * What could not be determined about the given component ({@link #UNDETERMINED_PROPERTY}),
	 * <code>null</code> if nothing is noted.
	 */
	public static String getUndetermined(Component component) {
		return property(component.getProperties(), UNDETERMINED_PROPERTY);
	}

	/**
	 * Whether at least one license of the given component is known.
	 */
	public static boolean hasLicense(Component component) {
		LicenseChoice licenses = component.getLicenses();
		return licenses != null && licenses.getItems() != null && !licenses.getItems().isEmpty();
	}

	/**
	 * The value of the first property with the given name, <code>null</code> if there is none.
	 */
	public static String property(List<Property> properties, String name) {
		if (properties == null) {
			return null;
		}
		return properties.stream()
			.filter(property -> name.equals(property.getName()))
			.map(Property::getValue)
			.findFirst()
			.orElse(null);
	}

	/**
	 * The name of the given component with its group, which is part of the name in some lists.
	 */
	public static String getFullName(Component component) {
		String group = component.getGroup();
		String name = component.getName();
		if (isBlank(group) || name.startsWith(group + "/")) {
			return name;
		}
		return group + "/" + name;
	}

	/**
	 * The address of the website of the given component, or of its source code if it names no
	 * website. <code>null</code>, if there is neither.
	 */
	public static String getWebsite(Component component) {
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
			.filter(url -> !isBlank(url))
			.findFirst()
			.orElse(null);
	}

	/**
	 * The organization or person that made the given component, with its name and at most one address.
	 * <code>null</code>, if the component names none.
	 */
	public static OrganizationalEntity getManufacturer(Component component) {
		for (OrganizationalEntity entity : new OrganizationalEntity[] { component.getManufacturer(),
			component.getSupplier() }) {
			if (entity != null && !isBlank(entity.getName())) {
				List<String> urls = entity.getUrls();
				return manufacturer(entity.getName(), urls == null || urls.isEmpty() ? null : urls.get(0));
			}
		}
		return Stream.of(component.getPublisher(), component.getAuthor(), authors(component))
			.filter(value -> !isBlank(value))
			.findFirst()
			.map(name -> manufacturer(name, null))
			.orElse(null);
	}

	static OrganizationalEntity manufacturer(String name, String url) {
		OrganizationalEntity result = new OrganizationalEntity();
		result.setName(name);
		if (url != null) {
			result.setUrls(List.of(url));
		}
		return result;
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

	private static String nonNull(String value) {
		return value == null ? "" : value;
	}

	@Override
	public String toString() {
		return getCoordinates();
	}

}
