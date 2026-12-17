/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.build.maven.sbom;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.cyclonedx.model.Component;
import org.cyclonedx.model.License;
import org.cyclonedx.model.LicenseChoice;
import org.cyclonedx.model.LicenseItem;
import org.cyclonedx.util.LicenseResolver;

/**
 * Adjustment of the licenses of libraries: a {@link LicenseCorrections correction} where there is
 * one, otherwise the declared licenses with their names replaced by SPDX identifiers where the name
 * or the address of the license is known to {@link LicenseResolver}.
 */
public class LicenseNormalizer {

	/**
	 * Names (in lower case) {@link LicenseResolver} maps to one version or variant of a license,
	 * although they name a family of licenses with different conditions.
	 */
	private static final Set<String> AMBIGUOUS_NAMES = Set.of(
		"apache license", "apache software licenses",
		"bsd", "bsd license", "the bsd license",
		"cddl", "cddl license",
		"mozilla public license");

	private final List<LicenseCorrections> _corrections;

	private final Map<String, Optional<LicenseChoice>> _resolved = new HashMap<>();

	/**
	 * Creates a {@link LicenseNormalizer}.
	 *
	 * @param corrections
	 *        The corrections to apply. The first one with an entry for a library wins.
	 */
	public LicenseNormalizer(List<LicenseCorrections> corrections) {
		_corrections = corrections;
	}

	/**
	 * Adjusts the licenses of the given library in place.
	 */
	public void normalize(Library library) {
		Component component = library.getComponent();
		for (LicenseCorrections corrections : _corrections) {
			if (corrections.apply(component)) {
				return;
			}
		}

		LicenseChoice licenses = component.getLicenses();
		if (licenses == null || licenses.getItems() == null) {
			return;
		}
		for (LicenseItem item : licenses.getItems()) {
			License license = item.getLicense();
			if (license != null) {
				normalize(item, license);
			}
		}
	}

	private void normalize(LicenseItem item, License license) {
		LicenseChoice choice;
		if (license.getId() != null) {
			choice = resolve(license.getId());
		} else {
			choice = resolveName(license.getName());
			if (choice == null) {
				choice = resolve(license.getUrl());
			}
		}
		if (choice == null) {
			return;
		}

		LicenseItem resolved = choice.getItems().get(0);
		if (resolved.getExpression() != null) {
			item.setLicense(null);
			item.setExpression(resolved.getExpression());
			return;
		}
		license.setId(resolved.getLicense().getId());
		license.setName(null);
		if (Library.isBlank(license.getUrl())) {
			license.setUrl(resolved.getLicense().getUrl());
		}
	}

	private LicenseChoice resolveName(String name) {
		if (name == null || AMBIGUOUS_NAMES.contains(name.trim().toLowerCase(Locale.ROOT))) {
			return null;
		}
		return resolve(name);
	}

	private LicenseChoice resolve(String text) {
		if (Library.isBlank(text)) {
			return null;
		}
		return _resolved.computeIfAbsent(text, key -> Optional.ofNullable(LicenseResolver.resolve(key, false)))
			.orElse(null);
	}

}
