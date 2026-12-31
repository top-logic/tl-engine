/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.mail;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.io.UnsupportedEncodingException;
import java.nio.charset.Charset;
import java.nio.charset.IllegalCharsetNameException;
import java.nio.charset.StandardCharsets;
import java.nio.charset.UnsupportedCharsetException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;
import org.jsoup.nodes.TextNode;

import jakarta.mail.BodyPart;
import jakarta.mail.MessagingException;
import jakarta.mail.Multipart;
import jakarta.mail.Part;
import jakarta.mail.internet.ContentType;
import jakarta.mail.internet.MimePart;
import jakarta.mail.internet.MimeUtility;

import com.top_logic.ai.core.scripting.HtmlToMarkdown;
import com.top_logic.basic.io.FileUtilities;

/**
 * The text and the attachments of a mail.
 *
 * <p>
 * A mail comes from anybody, so its structure is limited in depth and size. Nothing is loaded from
 * another server: a picture in the text is represented by its description. What a mail program would not
 * show is left out, so that nobody hides a text for the agent in a mail the user finds harmless.
 * </p>
 */
final class MailContent {

	/** Which text to take from a mail that has it as plain text and as HTML. */
	enum Preference {
		/** The plain text. */
		PLAIN,

		/** The HTML text, which the recipients see, also with what is hidden in it. */
		COMPLETE_HTML;
	}

	/**
	 * A file of a mail.
	 *
	 * @param number
	 *        Its position in the mail, starting with 1.
	 * @param size
	 *        The approximate number of its bytes, -1 if unknown.
	 */
	record Attachment(int number, String name, String contentType, long size, Part part) {

		/** Reads the file, but at most one byte more than the given limit. */
		byte[] read(int limit) throws IOException, MessagingException {
			try (InputStream in = part.getInputStream()) {
				return in.readNBytes(limit + 1);
			}
		}

	}

	private static final int MAX_DEPTH = 10;

	private static final int MAX_PARTS = 200;

	/** How many characters of HTML are read for one of text. */
	private static final int HTML_FACTOR = 20;

	/** The name of an attachment without one. */
	static final String DEFAULT_NAME = "attachment";

	/** Styles, without white space, of an element that shows nothing of its content. */
	private static final Pattern HIDDEN = Pattern.compile(
		"(^|;)(display:none|visibility:hidden|mso-hide:all|opacity:0(\\.0+)?(;|!|$))");

	/** Styles of an element without height, which hides its content together with {@link #CLIPPED}. */
	private static final Pattern NO_HEIGHT = Pattern.compile("(^|;)(max-)?height:0(\\.0+)?(px)?(;|!|$)");

	private static final Pattern CLIPPED = Pattern.compile("(^|;)overflow(-y)?:hidden");

	/** The size of the text of an element. */
	private static final Pattern FONT_SIZE = Pattern.compile("(^|;)font-size:([^;!]+)");

	private static final Pattern ZERO = Pattern.compile("0(\\.0+)?[a-z%]*");

	private final int _maxChars;

	private final Preference _preference;

	private final StringBuilder _text = new StringBuilder();

	private final List<Attachment> _attachments = new ArrayList<>();

	private boolean _truncated;

	private int _parts;

	private MailContent(int maxChars, Preference preference) {
		_maxChars = maxChars;
		_preference = preference;
	}

	/**
	 * Reads the given mail.
	 *
	 * @param maxChars
	 *        The number of characters after which the text is cut.
	 */
	static MailContent read(Part mail, int maxChars, Preference preference) throws MessagingException {
		MailContent result = new MailContent(maxChars, preference);
		result.add(mail, 0);
		return result;
	}

	/** The text, as plain text or Markdown. */
	String text() {
		return _text.toString();
	}

	/** Whether the mail has more than {@link #text()} and {@link #attachments()} show. */
	boolean isTruncated() {
		return _truncated;
	}

	/** The files, also pictures shown within the text. */
	List<Attachment> attachments() {
		return _attachments;
	}

	private void add(Part part, int depth) throws MessagingException {
		if (depth > MAX_DEPTH || ++_parts > MAX_PARTS) {
			_truncated = true;
			return;
		}
		if (part.isMimeType("multipart/*")) {
			Multipart parts = multipart(part);
			if (parts == null) {
				addAttachment(part);
			} else if (part.isMimeType("multipart/alternative")) {
				addAlternative(parts, depth);
			} else {
				for (int n = 0; n < parts.getCount() && _parts <= MAX_PARTS; n++) {
					add(parts.getBodyPart(n), depth + 1);
				}
			}
		} else if (isText(part)) {
			appendText(readText(part));
		} else {
			addAttachment(part);
		}
	}

	private static Multipart multipart(Part part) throws MessagingException {
		try {
			return part.getContent() instanceof Multipart parts ? parts : null;
		} catch (IOException ex) {
			throw new MessagingException("A part of the mail cannot be read.", ex);
		}
	}

	/** Adds one of several forms of the same content, and what is no text of the others. */
	private void addAlternative(Multipart forms, int depth) throws MessagingException {
		BodyPart plain = null;
		BodyPart html = null;
		List<BodyPart> others = new ArrayList<>();
		for (int n = 0; n < Math.min(forms.getCount(), MAX_PARTS); n++) {
			BodyPart form = forms.getBodyPart(n);
			if (plain == null && form.isMimeType("text/plain") && isText(form)) {
				plain = form;
			} else if (html == null && (form.isMimeType("multipart/*") || form.isMimeType("text/html") && isText(form))) {
				html = form;
			} else {
				others.add(form);
			}
		}
		if (plain != null && html != null) {
			String text = _preference == Preference.PLAIN ? readText(plain) : "";
			if (text.isBlank()) {
				add(html, depth + 1);
			} else {
				_parts++;
				appendText(text);
			}
		} else if (plain != null || html != null) {
			add(plain != null ? plain : html, depth + 1);
		}
		for (BodyPart other : others) {
			add(other, depth + 1);
		}
	}

	private static boolean isText(Part part) throws MessagingException {
		return (part.isMimeType("text/plain") || part.isMimeType("text/html"))
			&& !Part.ATTACHMENT.equalsIgnoreCase(disposition(part)) && part.getFileName() == null;
	}

	private static String disposition(Part part) {
		try {
			return part.getDisposition();
		} catch (MessagingException ex) {
			// Malformed, so it says nothing.
			return null;
		}
	}

	private String readText(Part part) throws MessagingException {
		boolean html = part.isMimeType("text/html");
		int limit = html ? _maxChars * HTML_FACTOR : _maxChars;
		String text;
		try (InputStream in = part.getInputStream(); Reader reader = new InputStreamReader(in, charset(part))) {
			char[] buffer = new char[8192];
			StringBuilder result = new StringBuilder();
			int read;
			while (result.length() <= limit && (read = reader.read(buffer)) >= 0) {
				result.append(buffer, 0, read);
			}
			if (result.length() > limit) {
				_truncated = true;
				result.setLength(limit);
			}
			text = result.toString();
		} catch (IOException ex) {
			throw new MessagingException("The text of the mail cannot be read.", ex);
		}
		return html ? toMarkdown(text, _preference == Preference.COMPLETE_HTML) : text.replace("\r\n", "\n");
	}

	private static Charset charset(Part part) {
		try {
			String name = new ContentType(part.getContentType()).getParameter("charset");
			return name == null ? StandardCharsets.UTF_8 : Charset.forName(MimeUtility.javaCharset(name));
		} catch (MessagingException | IllegalCharsetNameException | UnsupportedCharsetException ex) {
			return StandardCharsets.UTF_8;
		}
	}

	/** The text of an HTML mail, a picture as its description. */
	private static String toMarkdown(String html, boolean withHidden) {
		Document document = Jsoup.parse(html);
		if (!withHidden) {
			removeHidden(document.body(), false);
		}
		for (Element image : document.select("img")) {
			String alt = image.attr("alt").strip();
			image.replaceWith(new TextNode(alt.isEmpty() ? "" : "[" + alt + "]"));
		}
		return HtmlToMarkdown.convert(document.body());
	}

	/**
	 * Removes what a mail program would not show from the content of the given element.
	 *
	 * @param noSize
	 *        Whether the text of the element has the size zero. An element within it may have another one:
	 *        this is a usual way to lay out a mail.
	 */
	private static void removeHidden(Element parent, boolean noSize) {
		for (Node child : List.copyOf(parent.childNodes())) {
			if (child instanceof Element element) {
				String style = element.attr("style").replaceAll("\\s+", "").toLowerCase(Locale.ROOT);
				if (element.hasAttr("hidden") || HIDDEN.matcher(style).find()
					|| NO_HEIGHT.matcher(style).find() && CLIPPED.matcher(style).find()) {
					element.remove();
					continue;
				}
				Matcher size = FONT_SIZE.matcher(style);
				removeHidden(element, size.find() ? ZERO.matcher(size.group(2)).matches() : noSize);
			} else if (noSize && child instanceof TextNode) {
				child.remove();
			}
		}
	}

	private void appendText(String text) {
		String stripped = text.strip();
		if (stripped.isEmpty()) {
			return;
		}
		if (_text.length() > 0) {
			_text.append("\n\n");
		}
		_text.append(stripped);
		if (_text.length() > _maxChars) {
			_text.setLength(_maxChars);
			_truncated = true;
		}
	}

	private void addAttachment(Part part) throws MessagingException {
		String type;
		try {
			type = new ContentType(part.getContentType()).getBaseType().toLowerCase(Locale.ROOT);
		} catch (MessagingException ex) {
			type = "application/octet-stream";
		}
		long size = part.getSize();
		if (size > 0 && part instanceof MimePart mime && "base64".equalsIgnoreCase(encoding(mime))) {
			// The server counts the encoded characters, with a line break after 76 of them.
			size = size * 76 / 78 * 3 / 4;
		}
		_attachments.add(new Attachment(_attachments.size() + 1, fileName(part, type), type, size, part));
	}

	private static String encoding(MimePart part) {
		try {
			return part.getEncoding();
		} catch (MessagingException ex) {
			return null;
		}
	}

	private static String fileName(Part part, String type) {
		String name;
		try {
			name = part.getFileName();
		} catch (MessagingException ex) {
			name = null;
		}
		String defaultName = type.equals("message/rfc822") ? "mail.eml" : DEFAULT_NAME;
		return FileUtilities.singleName(name == null ? null : decode(name), defaultName);
	}

	/** The given text of a header with its encoded words (RFC 2047) decoded. */
	static String decode(String text) {
		try {
			return MimeUtility.decodeText(text);
		} catch (UnsupportedEncodingException ex) {
			return text;
		}
	}

}
