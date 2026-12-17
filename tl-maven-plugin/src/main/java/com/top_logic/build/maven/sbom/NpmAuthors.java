/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.build.maven.sbom;

import java.util.Arrays;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.cyclonedx.model.Component;
import org.cyclonedx.util.BomUtils;

import com.github.packageurl.PackageURL;

/**
 * Splits the author of an NPM package into name and address.
 *
 * <p>
 * A <code>package.json</code> names the author in a single text of the form <code>Jane Doe
 * &lt;jane@example.org&gt; (https://example.org)</code>, in which e-mail address and website are
 * optional.
 * </p>
 */
class NpmAuthors {

	/** A part of the text in angle brackets or parentheses. */
	private static final Pattern BRACKETS = Pattern.compile("<([^<>]*)>|\\(([^()]*)\\)");

	private static final Pattern WHITESPACE = Pattern.compile("\\s+");

	private static final Pattern WEB_ADDRESS = Pattern.compile("https?://\\S+", Pattern.CASE_INSENSITIVE);

	private NpmAuthors() {
		// Utility class.
	}

	/**
	 * Adjusts the author of the given component in place, if it is an NPM package.
	 *
	 * <p>
	 * An author with a website becomes the {@link Component#getManufacturer() manufacturer}, because
	 * this is the only property with an address. E-mail addresses are dropped.
	 * </p>
	 */
	static void adjust(Component component) {
		String author = component.getAuthor();
		if (Library.isBlank(author) || !isNpm(component)) {
			return;
		}

		String website = null;
		StringBuilder rest = new StringBuilder();
		Matcher matcher = BRACKETS.matcher(author);
		int end = 0;
		while (matcher.find()) {
			String content = (matcher.group(1) != null ? matcher.group(1) : matcher.group(2)).trim();
			rest.append(author, end, matcher.start());
			if (isWebAddress(content)) {
				if (website == null) {
					website = content;
				}
			} else if (!isMailAddress(content)) {
				rest.append(matcher.group());
			}
			end = matcher.end();
		}
		rest.append(author, end, author.length());

		String name = Arrays.stream(WHITESPACE.split(rest))
			.filter(word -> !isMailAddress(word))
			.collect(Collectors.joining(" "))
			.trim();
		if (website == null && isWebAddress(name)) {
			website = name;
		}
		if (name.isEmpty()) {
			name = website;
		}

		if (website != null && component.getManufacturer() == null) {
			component.setAuthor(null);
			component.setManufacturer(Library.manufacturer(name, website));
		} else {
			component.setAuthor(name);
		}
	}

	private static boolean isNpm(Component component) {
		PackageURL purl = PackageUrls.parse(component.getPurl());
		return purl != null && PackageURL.StandardTypes.NPM.equals(purl.getType());
	}

	private static boolean isWebAddress(String text) {
		return WEB_ADDRESS.matcher(text).matches() && BomUtils.validateUriString(text);
	}

	private static boolean isMailAddress(String text) {
		// The scope of a package starts with the same character.
		int at = text.indexOf('@');
		return at > 0 && at < text.length() - 1 && text.indexOf(' ') < 0 && !isWebAddress(text);
	}

}
