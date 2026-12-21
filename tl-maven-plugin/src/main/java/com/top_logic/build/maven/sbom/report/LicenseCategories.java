/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.build.maven.sbom.report;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import javax.xml.parsers.ParserConfigurationException;

import org.cyclonedx.model.Component;
import org.cyclonedx.model.License;
import org.cyclonedx.model.LicenseItem;
import org.w3c.dom.Element;
import org.xml.sax.SAXException;

import com.github.packageurl.PackageURL;

import com.top_logic.basic.core.xml.DOMUtil;
import com.top_logic.build.maven.sbom.Library;
import com.top_logic.build.maven.sbom.PackageUrls;

/**
 * Assignment of licenses to {@link LicenseCategory categories}.
 *
 * <p>
 * The assignment is maintained in an XML file:
 * </p>
 *
 * <pre>
 * &lt;license-categories&gt;
 *    &lt;category id="permissive"&gt;
 *       &lt;license id="MIT"/&gt;
 *       &lt;license name="My License"/&gt;
 *       &lt;exception id="LLVM-exception"/&gt;
 *    &lt;/category&gt;
 * &lt;/license-categories&gt;
 * </pre>
 *
 * <p>
 * A license is given by its SPDX identifier ({@value #ID_ATTR}), or by the {@value #NAME_ATTR} a
 * library uses for a license without such identifier. Case is irrelevant. An
 * {@value #EXCEPTION_ELEMENT} relaxes a license to the given category: <code>GPL-2.0-only WITH
 * Classpath-exception-2.0</code> is in the category of the exception, if this is more permissive than
 * the one of the license.
 * </p>
 *
 * <p>
 * A license without assignment is {@link LicenseCategory#UNDETERMINED}.
 * </p>
 */
public class LicenseCategories {

	/** Resource with the assignment shipped with this plugin. */
	public static final String DEFAULT_RESOURCE = "license-categories.xml";

	/** Root element of the file. */
	public static final String ROOT_ELEMENT = "license-categories";

	/** Element with the licenses of a category. */
	public static final String CATEGORY_ELEMENT = "category";

	/** Element with a license in a {@link #CATEGORY_ELEMENT}. */
	public static final String LICENSE_ELEMENT = "license";

	/** Element with an exception to licenses in a {@link #CATEGORY_ELEMENT}. */
	public static final String EXCEPTION_ELEMENT = "exception";

	/**
	 * Attribute with the {@link LicenseCategory#getId() name} of a category, or the SPDX identifier of
	 * a license or exception.
	 */
	public static final String ID_ATTR = "id";

	/** Attribute of {@link #LICENSE_ELEMENT} with the name of a license without SPDX identifier. */
	public static final String NAME_ATTR = "name";

	/** Licenses by their identifier or name in lower case. */
	private final Map<String, LicenseCategory> _licenses = new HashMap<>();

	private final Map<String, LicenseCategory> _exceptions = new HashMap<>();

	/**
	 * Creates the assignment.
	 *
	 * @param overrides
	 *        File whose entries take precedence over those shipped with this plugin, <code>null</code>
	 *        for none.
	 */
	public static LicenseCategories load(File overrides) throws IOException {
		LicenseCategories result = new LicenseCategories();
		try (InputStream in = LicenseCategories.class.getResourceAsStream(DEFAULT_RESOURCE)) {
			result.add(in, DEFAULT_RESOURCE);
		}
		if (overrides != null) {
			if (!overrides.isFile()) {
				throw new IOException("File with license categories does not exist: " + overrides.getAbsolutePath());
			}
			try (InputStream in = Files.newInputStream(overrides.toPath())) {
				result.add(in, overrides.getPath());
			}
		}
		return result;
	}

	/**
	 * Adds the entries of the given file, which replace existing ones.
	 *
	 * @param source
	 *        Description of the origin of the data for messages.
	 */
	void add(InputStream in, String source) throws IOException {
		LicenseCategories added = new LicenseCategories();
		try {
			added.parse(DOMUtil.newDocumentBuilder().parse(in).getDocumentElement());
		} catch (SAXException | ParserConfigurationException | IllegalArgumentException ex) {
			throw new IOException("Invalid license categories '" + source + "': " + ex.getMessage(), ex);
		}
		_licenses.putAll(added._licenses);
		_exceptions.putAll(added._exceptions);
	}

	private void parse(Element root) {
		checkElement(root, ROOT_ELEMENT);
		for (Element categoryElement : DOMUtil.elements(root)) {
			checkElement(categoryElement, CATEGORY_ELEMENT);
			LicenseCategory category = LicenseCategory.byId(categoryElement.getAttribute(ID_ATTR));
			for (Element entry : DOMUtil.elements(categoryElement)) {
				boolean exception = EXCEPTION_ELEMENT.equals(entry.getTagName());
				if (!exception) {
					checkElement(entry, LICENSE_ELEMENT);
				}
				String id = entry.getAttribute(ID_ATTR);
				String name = exception ? "" : entry.getAttribute(NAME_ATTR);
				if (id.isBlank() == name.isBlank()) {
					throw new IllegalArgumentException("Element '" + entry.getTagName() + "' in category '"
						+ category.getId() + "' must have "
						+ (exception ? "the attribute '" + ID_ATTR + "'."
							: "either the attribute '" + ID_ATTR + "' or the attribute '" + NAME_ATTR + "'."));
				}
				String key = key(id.isBlank() ? name : id);
				if ((exception ? _exceptions : _licenses).put(key, category) != null) {
					throw new IllegalArgumentException("Duplicate entry for '" + key + "'.");
				}
			}
		}
	}

	private static void checkElement(Element element, String expectedName) {
		if (!expectedName.equals(element.getTagName())) {
			throw new IllegalArgumentException(
				"Unexpected element '" + element.getTagName() + "', expected '" + expectedName + "'.");
		}
	}

	private static String key(String license) {
		return license.trim().toLowerCase(Locale.ROOT);
	}

	/**
	 * The category of a single license.
	 *
	 * @param license
	 *        SPDX identifier, optionally followed by <code>+</code> for later versions, or name.
	 */
	LicenseCategory getLicense(String license) {
		String key = key(license);
		LicenseCategory result = _licenses.get(key);
		if (result == null && key.endsWith("+")) {
			result = _licenses.get(key.substring(0, key.length() - 1));
		}
		return result == null ? LicenseCategory.UNDETERMINED : result;
	}

	/**
	 * The category of a license with an exception. An unknown exception is ignored, because an
	 * exception only grants additional permissions.
	 */
	LicenseCategory getLicense(String license, String exception) {
		LicenseCategory result = getLicense(license);
		LicenseCategory relaxed = _exceptions.get(key(exception));
		return result == LicenseCategory.UNDETERMINED || relaxed == null ? result : result.or(relaxed);
	}

	/**
	 * The licenses of the given library as a single text.
	 *
	 * <p>
	 * Several licenses in the project model of a Maven artifact are alternatives to choose from, as
	 * specified for the POM. In all other cases, each of them applies.
	 * </p>
	 *
	 * @return The empty string for a library without license.
	 */
	public static String getText(Component library) {
		if (!Library.hasLicense(library)) {
			return "";
		}
		List<LicenseItem> items = library.getLicenses().getItems();
		if (items.size() == 1) {
			return text(items.get(0));
		}
		StringBuilder result = new StringBuilder();
		for (LicenseItem item : items) {
			if (result.length() > 0) {
				result.append(hasAlternatives(library) ? " OR " : " AND ");
			}
			String text = text(item);
			result.append(item.getLicense() == null && text.indexOf(' ') >= 0 ? "(" + text + ")" : text);
		}
		return result.toString();
	}

	/**
	 * The category of the licenses of the given library.
	 *
	 * @see #getText(Component)
	 */
	public LicenseCategory getCategory(Component library) {
		if (!Library.hasLicense(library)) {
			return LicenseCategory.UNDETERMINED;
		}
		LicenseCategory result = null;
		for (LicenseItem item : library.getLicenses().getItems()) {
			LicenseCategory category = getCategory(item);
			result = result == null ? category
				: hasAlternatives(library) ? result.or(category) : result.and(category);
		}
		return result;
	}

	private LicenseCategory getCategory(LicenseItem item) {
		String text = text(item);
		LicenseCategory result = getLicense(text);
		return result == LicenseCategory.UNDETERMINED ? LicenseExpression.evaluate(text, this) : result;
	}

	private static boolean hasAlternatives(Component library) {
		PackageURL purl = PackageUrls.parse(library.getPurl());
		return purl != null && PackageURL.StandardTypes.MAVEN.equals(purl.getType())
			&& Library.isBlank(purl.getSubpath());
	}

	private static String text(LicenseItem item) {
		License license = item.getLicense();
		String result;
		if (license != null) {
			result = license.getId() != null ? license.getId() : license.getName();
		} else if (item.getExpression() != null) {
			result = item.getExpression().getValue();
		} else {
			result = item.getExpressionDetailed() == null ? null : item.getExpressionDetailed().getExpression();
		}
		return result == null ? "" : result.trim();
	}

}
