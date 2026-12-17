/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.build.maven.sbom;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.xml.parsers.ParserConfigurationException;

import org.cyclonedx.model.Component;
import org.cyclonedx.model.License;
import org.cyclonedx.model.LicenseChoice;
import org.cyclonedx.util.LicenseResolver;
import org.w3c.dom.Attr;
import org.w3c.dom.Element;
import org.w3c.dom.NamedNodeMap;
import org.xml.sax.SAXException;

import com.github.packageurl.MalformedPackageURLException;
import com.github.packageurl.PackageURL;

import com.top_logic.basic.core.xml.DOMUtil;

/**
 * Licenses of libraries whose own metadata names a wrong license, an imprecise one, or none.
 *
 * <p>
 * The corrections are maintained in an XML file:
 * </p>
 *
 * <pre>
 * &lt;license-corrections&gt;
 *    &lt;library purl="pkg:npm/%40my-scope/my-lib"&gt;
 *       &lt;license id="MIT"/&gt;
 *    &lt;/library&gt;
 *    &lt;library purl="pkg:maven/my.group/my-artifact@1.2.3"&gt;
 *       &lt;license name="My License" url="https://example.com/license"/&gt;
 *    &lt;/library&gt;
 * &lt;/license-corrections&gt;
 * </pre>
 *
 * <p>
 * The {@value #PURL_ATTR} selects a library by type, namespace and name. With a version, it applies
 * to this version only and takes precedence over an entry without one. The licenses given replace
 * all licenses the library declares. A license is given by its SPDX identifier ({@value #ID_ATTR}) or
 * by a {@value #NAME_ATTR}, optionally with the address of its text ({@value #URL_ATTR}).
 * </p>
 */
public class LicenseCorrections {

	/** Resource with the corrections shipped with this plugin. */
	public static final String DEFAULT_RESOURCE = "license-corrections.xml";

	/** Root element of the file. */
	public static final String ROOT_ELEMENT = "license-corrections";

	/** Element with the correction of a library. */
	public static final String LIBRARY_ELEMENT = "library";

	/** Attribute of {@link #LIBRARY_ELEMENT} with the package URL selecting the library. */
	public static final String PURL_ATTR = "purl";

	/** Element in {@link #LIBRARY_ELEMENT} with a license of the library. */
	public static final String LICENSE_ELEMENT = "license";

	/** Attribute of {@link #LICENSE_ELEMENT} with the SPDX identifier of the license. */
	public static final String ID_ATTR = "id";

	/** Attribute of {@link #LICENSE_ELEMENT} with the name of a license without SPDX identifier. */
	public static final String NAME_ATTR = "name";

	/** Attribute of {@link #LICENSE_ELEMENT} with the address of the license text. */
	public static final String URL_ATTR = "url";

	/** The corrected licenses by the package URL selecting the library. */
	private final Map<String, List<LicenseData>> _licensesByPurl = new LinkedHashMap<>();

	private final Set<String> _matched = new HashSet<>();

	private final String _source;

	private LicenseCorrections(String source) {
		_source = source;
	}

	/**
	 * The corrections shipped with this plugin.
	 */
	public static LicenseCorrections loadDefault() throws IOException {
		try (InputStream in = LicenseCorrections.class.getResourceAsStream(DEFAULT_RESOURCE)) {
			return load(in, DEFAULT_RESOURCE);
		}
	}

	/**
	 * Reads the corrections from the given file.
	 */
	public static LicenseCorrections load(File file) throws IOException {
		if (!file.isFile()) {
			throw new IOException("File with license corrections does not exist: " + file.getAbsolutePath());
		}
		try (InputStream in = Files.newInputStream(file.toPath())) {
			return load(in, file.getPath());
		}
	}

	/**
	 * Reads the corrections from the given stream.
	 *
	 * @param source
	 *        Description of the origin of the data for messages.
	 */
	public static LicenseCorrections load(InputStream in, String source) throws IOException {
		LicenseCorrections result = new LicenseCorrections(source);
		try {
			result.parse(DOMUtil.newDocumentBuilder().parse(in).getDocumentElement());
		} catch (SAXException | ParserConfigurationException | IllegalArgumentException ex) {
			throw new IOException("Invalid license corrections '" + source + "': " + ex.getMessage(), ex);
		}
		return result;
	}

	private void parse(Element root) {
		checkElement(root, ROOT_ELEMENT, Set.of());
		for (Element library : DOMUtil.elements(root)) {
			checkElement(library, LIBRARY_ELEMENT, Set.of(PURL_ATTR));
			PackageURL purl = PackageUrls.parse(library.getAttribute(PURL_ATTR));
			if (purl == null) {
				throw new IllegalArgumentException(
					"Missing attribute '" + PURL_ATTR + "' of element '" + LIBRARY_ELEMENT + "'.");
			}

			List<LicenseData> licenses = new ArrayList<>();
			for (Element license : DOMUtil.elements(library)) {
				checkElement(license, LICENSE_ELEMENT, Set.of(ID_ATTR, NAME_ATTR, URL_ATTR));
				licenses.add(parseLicense(purl, license));
			}
			if (licenses.isEmpty()) {
				throw new IllegalArgumentException("No license given for '" + purl + "'.");
			}
			if (_licensesByPurl.put(purl.getCoordinates(), licenses) != null) {
				throw new IllegalArgumentException("Duplicate entry for '" + purl + "'.");
			}
		}
	}

	private static LicenseData parseLicense(PackageURL purl, Element element) {
		String id = attribute(element, ID_ATTR);
		String name = attribute(element, NAME_ATTR);
		String url = attribute(element, URL_ATTR);
		if ((id == null) == (name == null)) {
			throw new IllegalArgumentException("A license of '" + purl + "' must have either the attribute '" + ID_ATTR
				+ "' or the attribute '" + NAME_ATTR + "'.");
		}
		if (id != null) {
			LicenseChoice known = LicenseResolver.resolve(id, false);
			License license = known == null ? null : known.getItems().get(0).getLicense();
			if (license == null || !id.equals(license.getId())) {
				throw new IllegalArgumentException("Unknown SPDX license identifier '" + id + "' for '" + purl + "'.");
			}
			if (url == null) {
				url = license.getUrl();
			}
		}
		return new LicenseData(id, name, url);
	}

	private static void checkElement(Element element, String expectedName, Set<String> expectedAttributes) {
		if (!expectedName.equals(element.getTagName())) {
			throw new IllegalArgumentException(
				"Unexpected element '" + element.getTagName() + "', expected '" + expectedName + "'.");
		}
		NamedNodeMap attributes = element.getAttributes();
		for (int n = 0; n < attributes.getLength(); n++) {
			String name = ((Attr) attributes.item(n)).getName();
			if (!expectedAttributes.contains(name)) {
				throw new IllegalArgumentException(
					"Unexpected attribute '" + name + "' of element '" + expectedName + "'.");
			}
		}
	}

	private static String attribute(Element element, String name) {
		String value = element.getAttribute(name).trim();
		return value.isEmpty() ? null : value;
	}

	/**
	 * Replaces the licenses of the given library, if there is a correction for it.
	 *
	 * @return Whether there is a correction for the library.
	 */
	public boolean apply(Component component) {
		PackageURL purl = PackageUrls.parse(component.getPurl());
		if (purl == null) {
			return false;
		}
		List<LicenseData> general = lookup(withoutVersion(purl));
		List<LicenseData> specific = lookup(purl);
		List<LicenseData> licenses = specific != null ? specific : general;
		if (licenses == null) {
			return false;
		}

		LicenseChoice choice = new LicenseChoice();
		for (LicenseData data : licenses) {
			choice.addLicense(data.toLicense());
		}
		component.setLicenses(choice);
		return true;
	}

	private List<LicenseData> lookup(PackageURL purl) {
		String key = purl.getCoordinates();
		List<LicenseData> result = _licensesByPurl.get(key);
		if (result != null) {
			_matched.add(key);
		}
		return result;
	}

	private static PackageURL withoutVersion(PackageURL purl) {
		try {
			return new PackageURL(purl.getType(), purl.getNamespace(), purl.getName(), null, null, null);
		} catch (MalformedPackageURLException ex) {
			throw new IllegalArgumentException("Invalid package URL '" + purl + "': " + ex.getMessage(), ex);
		}
	}

	/**
	 * The package URLs of the corrections that have not matched any library so far, in the order of
	 * the file.
	 */
	public List<String> getUnmatched() {
		List<String> result = new ArrayList<>(_licensesByPurl.keySet());
		result.removeAll(_matched);
		return result;
	}

	/**
	 * Description of the origin of the corrections for messages.
	 */
	public String getSource() {
		return _source;
	}

	/**
	 * A license as given in the file.
	 */
	private record LicenseData(String id, String name, String url) {

		License toLicense() {
			License result = new License();
			result.setId(id);
			result.setName(name);
			result.setUrl(url);
			return result;
		}
	}

}
