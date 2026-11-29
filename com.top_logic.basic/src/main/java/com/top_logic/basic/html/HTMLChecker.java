/*
 * SPDX-FileCopyrightText: 2023 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.html;

import com.top_logic.basic.annotation.FrameworkInternal;
import com.top_logic.basic.exception.I18NException;

/**
 * Algorithm for filtering HTML contents for safety reasons.
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public interface HTMLChecker {

	/**
	 * Checks the given HTML fragment to contain only safe contents.
	 * 
	 * <p>
	 * HTML content is safe, if it cannot be used to generate a cross-site-scripting attack when
	 * injected into the UI of an arbitrary user. Save content must be a well-formed XML fragment
	 * (XML without necessarily having a single root tag) consisting only of tags, text and
	 * comments. Only certain tag and attribute names are allow in safe content.
	 * </p>
	 * 
	 * <p>
	 * The browser reads the content with its HTML parser, which can build other elements from it
	 * than an XML parser. Therefore, safe content contains only allowed elements and attributes
	 * also as the HTML parser of a browser reads it.
	 * </p>
	 * 
	 * @param html
	 *        The HTML string to be checked.
	 * @throws I18NException
	 *         If the given HTML contains content that is not guaranteed to be safe.
	 */
	void check(String html) throws I18NException;

	/**
	 * Checks the given HTML before it is written into a page as it is, for example the stored text
	 * of a display.
	 * 
	 * <p>
	 * Other than {@link #check(String)}, this check does not refuse a text only because it is no
	 * well-formed XML. A text passes if the HTML parser of a browser builds only allowed elements
	 * and attributes from it, and if the XML reading finds no element or attribute that is not
	 * allowed up to the first error of the XML syntax.
	 * </p>
	 * 
	 * @param html
	 *        The HTML string that is written into a page.
	 * @throws I18NException
	 *         If the given HTML contains content that is not guaranteed to be safe.
	 */
	@FrameworkInternal
	default void checkDisplay(String html) throws I18NException {
		check(html);
	}

	/**
	 * Checks the given tag name.
	 * 
	 * @param tag
	 *        The name of the tag.
	 * @throws I18NException
	 *         if the given tag is not allowed.
	 */
	void checkTag(String tag) throws I18NException;

	/**
	 * Checks the given attribute name and value.
	 * 
	 * @param tag
	 *        The tag in which the attribute occurs.
	 * @param attribute
	 *        The name of the attribute.
	 * @param value
	 *        The value of the attribute.
	 * @throws I18NException
	 *         if the given attribute value is not allowed.
	 */
	void checkAttribute(String tag, String attribute, String value) throws I18NException;

	/**
	 * Checks the given attribute value.
	 * 
	 * @param attribute
	 *        The name of the attribute.
	 * @param value
	 *        The value of the attribute.
	 * @throws I18NException
	 *         if the given attribute value is not allowed.
	 * 
	 * @see #checkAttribute(String, String, String)
	 */
	void checkAttributeValue(String attribute, String value) throws I18NException;

	/**
	 * The {@link AttributeChecker} for the given attribute name or <code>null</code>, if no checker
	 * is configured for this attribute.
	 */
	AttributeChecker getAttributeChecker(String attribute);

	/**
	 * Checks whether the given attribute is allowed.
	 * 
	 * @param tag
	 *        The tag in which the attribute occurs.
	 * @param attribute
	 *        The name of the attribute.
	 * @throws I18NException
	 *         if the given attribute is not allowed.
	 */
	void checkAttributeName(String tag, String attribute) throws I18NException;

	/**
	 * Whether the given tag name is allowed.
	 * 
	 * @param tag
	 *        To be checked tag name.
	 * @return TRUE if this tag is allowed, otherwise false.
	 */
	boolean isAllowedTagName(String tag);

	/**
	 * Whether an attribute with the given name can be used.
	 * 
	 * @param attribute
	 *        To be checked attribute name.
	 * @return TRUE if this attribute is allowed, otherwise false.
	 */
	boolean isAllowedAttributeName(String attribute);

}
