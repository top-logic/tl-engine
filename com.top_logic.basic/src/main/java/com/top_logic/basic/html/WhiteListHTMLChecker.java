/*
 * SPDX-FileCopyrightText: 2023 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.html;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Attribute;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.parser.Parser;

import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.exception.I18NException;
import com.top_logic.basic.html.SafeHTML.Config;

class WhiteListHTMLChecker implements HTMLChecker {

	private Set<String> _allowedAttributeNames;

	private List<String> _allowedAttributePrefixes;

	private Set<String> _allowedTagNames;

	private Map<String, AttributeChecker> _attributeChecker;

	/** Name of the attribute that declares the default namespace, and prefix of a declaration. */
	private static final String XMLNS = "xmlns";

	/**
	 * Name of the element that the check appends to the text, see {@link #check(String)}.
	 */
	private static final String END_PROBE = "tl-end-probe";

	/** Name of the element of a checkbox. */
	private static final String INPUT_TAG = "input";

	/** Value of the attribute {@value SafeHTML#TYPE_ATTR} of a checkbox. */
	private static final String CHECKBOX_TYPE = "checkbox";

	/** Attribute that makes a checkbox read-only. */
	private static final String DISABLED_ATTR = "disabled";

	/**
	 * The only attributes of a read-only checkbox, see {@link #isReadOnlyCheckbox(String, Element)}.
	 */
	private static final Set<String> READ_ONLY_CHECKBOX_ATTRIBUTES =
		Set.of(SafeHTML.TYPE_ATTR, DISABLED_ATTR, "checked");

	/**
	 * Creates a {@link WhiteListHTMLChecker}.
	 */
	public WhiteListHTMLChecker(InstantiationContext context, Config config) {
		initAllowedAttributes(config);
		initAllowedTags(config);
		initAttributeCheckers(context, config);
	}

	private void initAttributeCheckers(InstantiationContext context, Config config) {
		_attributeChecker = TypedConfiguration.getInstanceMap(context, config.getAttributeCheckers());
	}

	private void initAllowedTags(Config config) {
		_allowedTagNames = new HashSet<>(config.getAllowedTags());
	}

	private void initAllowedAttributes(Config config) {
		_allowedAttributeNames = new HashSet<>(config.getAllowedAttributes());
		_allowedAttributePrefixes = new ArrayList<>(config.getAllowedAttributePrefixes());
	}

	/**
	 * Checks the elements that the HTML parser of a browser builds from the given text.
	 *
	 * <p>
	 * The text is read as the content of a page, as the browser reads it when it loads a page that
	 * shows the text. When the browser loads a page, a start tag <code>html</code> or
	 * <code>body</code> in the text gives its attributes to that element of the page. A browser
	 * that reads the text as the content of a single element ignores these start tags. Each page
	 * has the elements <code>html</code>, <code>head</code> and <code>body</code>, so only their
	 * attributes are checked.
	 * </p>
	 *
	 * <p>
	 * An element whose content the browser reads as raw text, see
	 * {@link SafeHTML#RAW_TEXT_ELEMENTS}, must be closed by its own end tag within the text, so that
	 * its content ends within the text.
	 * </p>
	 *
	 * <p>
	 * A namespace declaration is no attribute, and a name with a prefix, such as
	 * <code>xml:lang</code>, is checked by its local part, so that texts with namespace forms pass.
	 * For the browser, a name with a prefix names no element and no attribute that has a function
	 * in the page. The attributes of such an element are checked as all others.
	 * </p>
	 *
	 * <p>
	 * A read-only checkbox is allowed, also when the element <code>input</code> is not, see
	 * {@link #isReadOnlyCheckbox(String, Element)}.
	 * </p>
	 *
	 * <p>
	 * The text must end in the state in which it starts, so that it ends where the next text of
	 * the page starts. Therefore, the text is read with an element after it, which the browser
	 * must build as an element: the text must not end inside a tag, a comment or raw text.
	 * </p>
	 */
	@Override
	public void check(String html) throws I18NException {
		Document document =
			Jsoup.parse(html + "<" + END_PROBE + ">", Parser.htmlParser().setTrackPosition(true));
		boolean endProbeBuilt = false;
		for (Element element : document.getAllElements()) {
			if (element == document) {
				continue;
			}
			if (element.nameIs(END_PROBE) && element.sourceRange().startPos() == html.length()) {
				endProbeBuilt = true;
				continue;
			}
			String name = element.normalName();
			if (SafeHTML.RAW_TEXT_ELEMENTS.contains(name) && element.endSourceRange().isImplicit()) {
				throw new UnsafeHTMLException(I18NConstants.MISSING_END_TAG.fill(name));
			}
			String tag = localName(name);
			if (isReadOnlyCheckbox(tag, element)) {
				continue;
			}
			if (!isPageElement(document, element)) {
				checkElementName(tag, element.attr(SafeHTML.TYPE_ATTR));
			}
			checkAttributes(tag, element);
		}
		if (!endProbeBuilt) {
			throw new UnsafeHTMLException(I18NConstants.OPEN_END);
		}
	}

	/**
	 * Checks the elements below the given element as {@link #check(String)} checks the elements of
	 * a text.
	 */
	@Override
	public void check(Element content) throws I18NException {
		for (Element element : content.getAllElements()) {
			if (element == content) {
				continue;
			}
			String tag = localName(element.normalName());
			if (isReadOnlyCheckbox(tag, element)) {
				continue;
			}
			checkElementName(tag, element.attr(SafeHTML.TYPE_ATTR));
			checkAttributes(tag, element);
		}
	}

	private void checkAttributes(String tag, Element element) throws I18NException {
		for (Attribute attribute : element.attributes()) {
			String attributeName = attribute.getKey();
			if (isNamespaceDeclaration(attributeName)) {
				continue;
			}
			checkAttribute(tag, localName(attributeName), attribute.getValue());
		}
	}

	/**
	 * The given name without its prefix, the name itself if it has no prefix.
	 */
	private static String localName(String name) {
		int separator = name.indexOf(':');
		return separator < 0 ? name : name.substring(separator + 1);
	}

	/**
	 * Whether the attribute with the given name declares a namespace.
	 */
	private static boolean isNamespaceDeclaration(String attribute) {
		return attribute.equals(XMLNS) || attribute.startsWith(XMLNS + ":");
	}

	/**
	 * Whether the given element is a read-only checkbox: an element <code>input</code> of the type
	 * <code>checkbox</code> that is <code>disabled</code>, with no attribute other than
	 * <code>type</code>, <code>disabled</code> and <code>checked</code>.
	 *
	 * <p>
	 * A Markdown task list item starts with such a checkbox. It cannot be changed, belongs to no
	 * form, sends nothing and runs nothing; without a name or an id, it cannot stand in for another
	 * element of the page either.
	 * </p>
	 *
	 * @param tag
	 *        The local name of the element.
	 */
	private static boolean isReadOnlyCheckbox(String tag, Element element) {
		if (!INPUT_TAG.equals(tag) || !isCheckboxType(element.attr(SafeHTML.TYPE_ATTR))
			|| !element.hasAttr(DISABLED_ATTR)) {
			return false;
		}
		for (Attribute attribute : element.attributes()) {
			if (!READ_ONLY_CHECKBOX_ATTRIBUTES.contains(attribute.getKey())) {
				return false;
			}
		}
		return true;
	}

	/**
	 * Whether the given value of the attribute {@value SafeHTML#TYPE_ATTR} makes an input a checkbox.
	 *
	 * <p>
	 * A browser compares the type ASCII case-insensitively. {@link String#equalsIgnoreCase(String)}
	 * alone also folds other characters, e.g. the Kelvin sign U+212A to <code>k</code>, and would
	 * pass a type the browser reads as an unknown one, which makes the input a text field.
	 * </p>
	 */
	private static boolean isCheckboxType(String type) {
		return type.chars().allMatch(c -> c < 0x80) && CHECKBOX_TYPE.equalsIgnoreCase(type);
	}

	/**
	 * Whether the given element is the element <code>html</code>, <code>head</code> or
	 * <code>body</code> of the given page.
	 */
	private static boolean isPageElement(Document document, Element element) {
		Element root = document.firstElementChild();
		return element == root
			|| (element.parent() == root && (element.nameIs("head") || element.nameIs("body")));
	}

	/**
	 * Checks the name of an element.
	 *
	 * <p>
	 * A script element of the type {@value SafeHTML#TEXT_TLSSCRIPT_TYPE} is allowed: the browser
	 * does not run it, it is shown only to edit it in the HTML editor. Its attributes are checked
	 * as the attributes of each other element.
	 * </p>
	 *
	 * @param tag
	 *        The local name of the element.
	 * @param type
	 *        The value of the attribute {@value SafeHTML#TYPE_ATTR} of the element,
	 *        <code>null</code> if it has none.
	 * @throws I18NException
	 *         If the element is not allowed.
	 */
	private void checkElementName(String tag, String type) throws I18NException {
		if (isAllowedTagName(tag)) {
			return;
		}
		if (SafeHTML.SCRIPT_TAG.equals(tag) && SafeHTML.TEXT_TLSSCRIPT_TYPE.equals(type)) {
			return;
		}
		throw new UnsafeHTMLException(I18NConstants.INVALID_TAG_NAME.fill(tag));
	}

	@Override
	public void checkTag(String tag) throws I18NException {
		if (!isAllowedTagName(tag)) {
			throw new UnsafeHTMLException(I18NConstants.INVALID_TAG_NAME.fill(tag));
		}
	}

	@Override
	public void checkAttribute(String tag, String attribute, String value) throws I18NException {
		checkAttributeName(tag, attribute);
		checkAttributeValue(attribute, value);
	}

	@Override
	public void checkAttributeValue(String attribute, String value) throws I18NException {
		AttributeChecker attributeChecker = getAttributeChecker(attribute);
		if (attributeChecker != null) {
			attributeChecker.check(value);
		}
	}

	@Override
	public AttributeChecker getAttributeChecker(String attribute) {
		return _attributeChecker.get(attribute);
	}

	@Override
	public void checkAttributeName(String tag, String attribute) throws I18NException {
		if (!isAllowedAttributeName(attribute)) {
			throw new UnsafeHTMLException(I18NConstants.INVALID_ATTRIBUTE_NAME.fill(attribute, tag));
		}
	}

	@Override
	public boolean isAllowedTagName(String tag) {
		return _allowedTagNames.contains(tag);
	}

	@Override
	public boolean isAllowedAttributeName(String attribute) {
		if (_allowedAttributeNames.contains(attribute)) {
			return true;
		}
		for (String prefix : _allowedAttributePrefixes) {
			if (attribute.startsWith(prefix)) {
				return true;
			}
		}
		return false;
	}
}