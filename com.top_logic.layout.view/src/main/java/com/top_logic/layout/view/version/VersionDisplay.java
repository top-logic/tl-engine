/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.version;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.List;
import java.util.stream.Collectors;

import com.top_logic.basic.version.model.License;
import com.top_logic.basic.version.model.Organisation;
import com.top_logic.basic.version.model.VersionInfo;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.common.ReactLinkControl;
import com.top_logic.layout.version.DependencyNameAccessor;
import com.top_logic.layout.version.LicenseAccessor;
import com.top_logic.layout.version.OrganizationAccessor;
import com.top_logic.layout.view.table.ColumnSetup;

/**
 * The texts and links a {@link VersionInfo} is shown with: its name linked to its home page, its
 * licenses linked to their texts and its organization linked to its home page.
 *
 * <p>
 * Names are the ones the accessors of the version table of the administration compute
 * ({@link DependencyNameAccessor}, {@link LicenseAccessor}, {@link OrganizationAccessor}). Every link
 * opens its address in a window of its own. An address that is no web address is not linked: the
 * text is shown without a link.
 * </p>
 */
public final class VersionDisplay {

	/** Separator of the names of several licenses in one text. */
	public static final String LICENSE_SEPARATOR = ", ";

	private static final String HTTP = "http";

	private static final String HTTPS = "https";

	private VersionDisplay() {
		// Static utility.
	}

	/**
	 * The name of the given software, its artifact ID if it has no name.
	 */
	public static String name(VersionInfo info) {
		return (String) DependencyNameAccessor.INSTANCE.getValue(info, null);
	}

	/**
	 * The address of the home page of the given software, {@code null} for none.
	 */
	public static String homepage(VersionInfo info) {
		return webAddress(info.getUrl());
	}

	/**
	 * The text naming the given software exactly: group and artifact ID and version, followed by
	 * its description where it has one.
	 */
	public static String details(VersionInfo info) {
		String coordinates = info.getGroupId() + ":" + info.getArtifactId() + " " + info.getVersion();
		String description = info.getDescription();
		if (description == null || description.isBlank()) {
			return coordinates;
		}
		return coordinates + "\n" + description.trim();
	}

	/**
	 * The name of the organization that released the given software, derived from its group ID if
	 * the software names none.
	 */
	public static String organization(VersionInfo info) {
		return (String) OrganizationAccessor.INSTANCE.getValue(info, null);
	}

	/**
	 * The address of the home page of the organization that released the given software,
	 * {@code null} for none.
	 */
	public static String organizationHomepage(VersionInfo info) {
		Organisation organization = info.getOrganization();
		return organization == null ? null : webAddress(organization.getUrl());
	}

	/**
	 * The names of the licenses of the given software, in one text.
	 */
	public static String licenses(VersionInfo info) {
		@SuppressWarnings("unchecked")
		List<String> names = (List<String>) LicenseAccessor.INSTANCE.getValue(info, null);
		return names.stream().collect(Collectors.joining(LICENSE_SEPARATOR));
	}

	/**
	 * The address of the text of the given license, {@code null} for none.
	 */
	public static String licenseText(License license) {
		return webAddress(license.getUrl());
	}

	/**
	 * The given address if it is a web address, {@code null} otherwise.
	 *
	 * <p>
	 * A web address is an absolute address of the scheme <code>http</code> or <code>https</code>.
	 * </p>
	 */
	public static String webAddress(String address) {
		if (address == null || address.isBlank()) {
			return null;
		}
		String trimmed = address.trim();
		try {
			URI uri = new URI(trimmed);
			String scheme = uri.getScheme();
			if (scheme == null || uri.getHost() == null) {
				return null;
			}
			if (!HTTP.equalsIgnoreCase(scheme) && !HTTPS.equalsIgnoreCase(scheme)) {
				return null;
			}
			return trimmed;
		} catch (URISyntaxException ex) {
			return null;
		}
	}

	/**
	 * The name of the given software linked to its home page, with the {@link #details(VersionInfo)}
	 * as tooltip.
	 */
	public static ReactLinkControl nameLink(ReactContext context, VersionInfo info) {
		ReactLinkControl link = new ReactLinkControl(context, name(info), homepage(info));
		link.setTooltip(details(info));
		return link;
	}

	/**
	 * The organization of the given software linked to its home page.
	 */
	public static ReactLinkControl organizationLink(ReactContext context, VersionInfo info) {
		return new ReactLinkControl(context, organization(info), organizationHomepage(info));
	}

	/**
	 * The licenses of the given software, each linked to its text, as the values of a field holding
	 * several of them are shown: one after the other, separated; in a table cell on one line, which
	 * ends with an ellipsis where it does not fit.
	 */
	public static ReactControl licenseLinks(ReactContext context, VersionInfo info) {
		return ColumnSetup.displayControl(context, VersionDisplay::licenseLink, info.getLicenses());
	}

	/**
	 * The name of the given {@link License} linked to its text.
	 */
	private static ReactControl licenseLink(ReactContext context, Object value) {
		License license = (License) value;
		ReactLinkControl link = new ReactLinkControl(context, license.getName(), licenseText(license));
		link.setTooltip(license.getComments());
		return link;
	}

}
