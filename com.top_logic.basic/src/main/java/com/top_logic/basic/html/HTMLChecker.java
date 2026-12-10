/*
 * SPDX-FileCopyrightText: 2023 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.html;

import org.jsoup.nodes.Element;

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
	 * injected into the UI of an arbitrary user. The check reads the content as the HTML parser of
	 * a browser reads it. Safe content gives only allowed elements and attributes to the browser,
	 * and it ends in the state in which it starts, so that it does not change how the browser reads
	 * the next content of the page. Safe content need not be well-formed XML.
	 * </p>
	 * 
	 * <p>
	 * The check is valid only for the exact text that it reads. Code that changes a checked text
	 * before it writes the text into a page, for example code that reads the text as XML and writes
	 * it again, must check the text that it writes.
	 * </p>
	 * 
	 * @param html
	 *        The HTML string to be checked.
	 * @throws I18NException
	 *         If the given HTML contains content that is not guaranteed to be safe.
	 */
	void check(String html) throws I18NException;

	/**
	 * Checks that the elements below the given element are only allowed elements with allowed
	 * attributes.
	 *
	 * <p>
	 * For code that has read a text with the HTML parser and works on the elements, so that it
	 * need not read the text again. The given element itself is not checked. The code that writes
	 * the elements into a page must write them so that the browser reads the same elements.
	 * </p>
	 *
	 * @param content
	 *        The element whose descendants are checked.
	 * @throws I18NException
	 *         If an element or an attribute below the given element is not allowed.
	 */
	void check(Element content) throws I18NException;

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
