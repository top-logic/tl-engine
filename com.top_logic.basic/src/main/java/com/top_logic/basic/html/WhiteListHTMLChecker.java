/*
 * SPDX-FileCopyrightText: 2023 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.html;

import java.io.StringReader;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Attribute;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.parser.Parser;

import com.top_logic.basic.ExceptionUtil;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.exception.I18NException;
import com.top_logic.basic.html.SafeHTML.Config;
import com.top_logic.basic.xml.XMLStreamUtil;

class WhiteListHTMLChecker implements HTMLChecker {

	private Set<String> _allowedAttributeNames;

	private List<String> _allowedAttributePrefixes;

	private Set<String> _allowedTagNames;

	private Map<String, AttributeChecker> _attributeChecker;

	/** Name of the attribute that declares the default namespace, and prefix of a declaration. */
	private static final String XMLNS = "xmlns";

	/**
	 * Name of the element that the browser reading appends to the text, see
	 * {@link #checkBrowserReading(String)}.
	 */
	private static final String END_PROBE = "tl-end-probe";

	private static final Pattern ENTITY_PATTERN = Pattern.compile("&([a-zA-Z]+);");

	/**
	 * Start tag of an HTML void element, which has no end tag in HTML, but must be closed in XML.
	 * Group 1 is the tag up to its end, group 2 the closing slash, if it is closed already.
	 */
	private static final Pattern VOID_ELEMENT_PATTERN = Pattern.compile(
		"(<(?:area|base|br|col|embed|hr|img|input|link|meta|param|source|track|wbr)\\b(?:[^>\"']|\"[^\"]*\"|'[^']*')*?)\\s*(/?)>",
		Pattern.CASE_INSENSITIVE);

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
	 * Checks the given text as XML and as the HTML parser of a browser reads it.
	 *
	 * <p>
	 * The browser reads a stored text with its HTML parser, and that reading can build other
	 * elements from a text than an XML parser. But the browser does not always get the stored text
	 * as it is: the engine also reads a stored text as XML, changes the document and writes it
	 * again, for example the classic display of a formatted text (image addresses, type icons,
	 * masked object links). After this rewrite, an element that only the XML reading finds is an
	 * element for the browser too. Therefore, a text passes only if both readings contain only
	 * allowed elements and attributes.
	 * </p>
	 */
	@Override
	public void check(String html) throws I18NException {
		checkXML(html, true);
		checkBrowserReading(html);
	}

	/**
	 * Checks the given text as the HTML parser of a browser reads it, and the elements and
	 * attributes that the XML reading finds up to an error of the XML syntax.
	 */
	@Override
	public void checkDisplay(String html) throws I18NException {
		checkBrowserReading(html);
		checkXML(html, false);
	}

	/**
	 * Checks the given text as XML.
	 *
	 * @param save
	 *        Whether the text is read for a save. For a display, a text that is no well-formed XML
	 *        is not refused for this alone: the check ends at the first error of the XML syntax.
	 *        And the names are read without case, as the browser reads them.
	 */
	private void checkXML(String html, boolean save) throws I18NException {
		try {
			XMLStreamReader in =
				XMLStreamUtil.getDefaultInputFactory().createXMLStreamReader(new StringReader(xml(html)));
			try {
				while (in.hasNext()) {
					int event = in.next();
					switch (event) {
						case XMLStreamConstants.START_ELEMENT:
							checkTag(in, save);
							break;
						case XMLStreamConstants.START_DOCUMENT:
						case XMLStreamConstants.END_DOCUMENT:
						case XMLStreamConstants.END_ELEMENT:
						case XMLStreamConstants.COMMENT:
						case XMLStreamConstants.CHARACTERS:
						case XMLStreamConstants.CDATA:
						case XMLStreamConstants.SPACE:
							// Considered safe.
							break;
						default:
							throw new UnsafeHTMLException(I18NConstants.UNEXPECTED_STRUCTURE.fill(event));
					}
				}
			} finally {
				in.close();
			}
		} catch (XMLStreamException ex) {
			if (save) {
				throw new UnsafeHTMLException(I18NConstants.INVALID_INPUT_STRUCTURE.fill(ExceptionUtil.reasonKey(ex)));
			}
		}
	}

	/**
	 * Checks the current tag that the given reader has started to read.
	 *
	 * @param withCase
	 *        Whether names are compared with their case.
	 */
	private void checkTag(XMLStreamReader in, boolean withCase) throws I18NException {
		String localName = name(in.getLocalName(), withCase);
		checkElementName(localName, in.getAttributeValue(null, SafeHTML.TYPE_ATTR));
		for (int n = 0, cnt = in.getAttributeCount(); n < cnt; n++) {
			String attributeName = name(in.getAttributeLocalName(n), withCase);
			String attributeValue = in.getAttributeValue(n);
			checkAttribute(localName, attributeName, attributeValue);
		}
	}

	private static String name(String name, boolean withCase) {
		return withCase ? name : name.toLowerCase(Locale.ROOT);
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
	 * The names are checked as the XML reading checks them: a namespace declaration is no
	 * attribute, and a name with a prefix, such as <code>xml:lang</code>, is checked by its local
	 * part. For the browser, a name with a prefix names no element and no attribute that has a
	 * function in the page. The attributes of such an element are checked as all others.
	 * </p>
	 *
	 * <p>
	 * The text must end in the state in which it starts, so that it ends where the next text of
	 * the page starts. Therefore, the text is read with an element after it, which the browser
	 * must build as an element: the text must not end inside a tag, a comment or raw text.
	 * </p>
	 */
	private void checkBrowserReading(String html) throws I18NException {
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
			if (!isPageElement(document, element)) {
				checkElementName(tag, element.attr(SafeHTML.TYPE_ATTR));
			}
			for (Attribute attribute : element.attributes()) {
				String attributeName = attribute.getKey();
				if (isNamespaceDeclaration(attributeName)) {
					continue;
				}
				checkAttribute(tag, localName(attributeName), attribute.getValue());
			}
		}
		if (!endProbeBuilt) {
			throw new UnsafeHTMLException(I18NConstants.OPEN_END);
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
	 * Whether the attribute with the given name declares a namespace for the XML reading.
	 */
	private static boolean isNamespaceDeclaration(String attribute) {
		return attribute.equals(XMLNS) || attribute.startsWith(XMLNS + ":");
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

	/**
	 * Add a root tag, close void elements, and replace named entities not defined by XML
	 * 
	 * @param html
	 *        the HTML string to convert.
	 * @return The converted XML string.
	 */
	private static String xml(String html) {
		html = closeVoidElements(html);
		Matcher matcher = ENTITY_PATTERN.matcher(html);

		StringBuilder buffer = new StringBuilder();
		buffer.append("<div>");
		int pos = 0;
		while (matcher.find(pos)) {
			buffer.append(html, pos, matcher.start());
			buffer.append(HTMLEntities.CHAR_BY_BY_NAME.get(matcher.group(1)));
			pos = matcher.end();
		}
		buffer.append(html, pos, html.length());
		buffer.append("</div>");

		return buffer.toString();
	}

	/**
	 * Closes each start tag of an HTML void element, e.g. <code>&lt;br&gt;</code>, so that the
	 * HTML can be read as XML.
	 */
	private static String closeVoidElements(String html) {
		Matcher matcher = VOID_ELEMENT_PATTERN.matcher(html);
		StringBuilder buffer = new StringBuilder();
		while (matcher.find()) {
			matcher.appendReplacement(buffer, Matcher.quoteReplacement(matcher.group(1) + "/>"));
		}
		matcher.appendTail(buffer);
		return buffer.toString();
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