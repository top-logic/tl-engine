/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.mcp.server.publication;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * A skill the MCP endpoint publishes, as an Agent Skill of a single file {@link #FILE_NAME}.
 *
 * <p>
 * The file is served as the resource {@link #uri()}, {@value #SCHEME}{@code <name>/}{@value #FILE_NAME},
 * of the MIME type {@value #MIME_TYPE}. It starts with a YAML front matter holding the
 * {@link #FRONTMATTER_NAME name} and {@link #FRONTMATTER_DESCRIPTION description} of the skill,
 * followed by its {@link #body() instructions}. The {@link #digest()} and {@link #size()} describe
 * exactly the bytes {@link #text()} is served as.
 * </p>
 *
 * @see <a href="https://agentskills.io/specification">Agent Skills specification</a>
 * @see McpSkillSource
 */
public final class McpSkill {

	/**
	 * The URI scheme the skill files are served under.
	 */
	public static final String SCHEME = "skill://";

	/**
	 * The name of the file of a skill, the last segment of its {@link #uri()}.
	 */
	public static final String FILE_NAME = "SKILL.md";

	/**
	 * The MIME type of a skill file.
	 */
	public static final String MIME_TYPE = "text/markdown";

	/**
	 * The front matter key of the {@link #name()}.
	 */
	public static final String FRONTMATTER_NAME = "name";

	/**
	 * The front matter key of the {@link #description()}.
	 */
	public static final String FRONTMATTER_DESCRIPTION = "description";

	/**
	 * The most characters a skill name may have.
	 */
	public static final int MAX_NAME_LENGTH = 64;

	/**
	 * The most characters a skill description may have.
	 */
	public static final int MAX_DESCRIPTION_LENGTH = 1024;

	/**
	 * What a skill name may be: lower-case letters and digits, in groups separated by single
	 * hyphens; at most {@link #MAX_NAME_LENGTH} characters, see {@link #isValidName(String)}.
	 */
	private static final Pattern NAME_PATTERN = Pattern.compile("[a-z0-9]+(?:-[a-z0-9]+)*");

	/**
	 * The digest algorithm of {@link #digest()}.
	 */
	private static final String DIGEST_ALGORITHM = "SHA-256";

	/**
	 * The prefix of {@link #digest()}, naming its algorithm.
	 */
	private static final String DIGEST_PREFIX = "sha256:";

	/**
	 * The line that opens and closes the front matter.
	 */
	private static final String FRONTMATTER_FENCE = "---";

	private final String _name;

	private final String _description;

	private final String _body;

	private final String _text;

	private final long _size;

	private final String _digest;

	/**
	 * Creates a {@link McpSkill}.
	 *
	 * @param name
	 *        See {@link #name()}; must be {@link #isValidName(String) valid}.
	 * @param description
	 *        See {@link #description()}.
	 * @param body
	 *        See {@link #body()}.
	 */
	public McpSkill(String name, String description, String body) {
		if (!isValidName(name)) {
			throw new IllegalArgumentException("Not a valid skill name: '" + name + "'.");
		}
		_name = name;
		_description = Objects.requireNonNull(description, "description");
		_body = Objects.requireNonNull(body, "body");
		_text = render(name, description, body);
		byte[] bytes = _text.getBytes(StandardCharsets.UTF_8);
		_size = bytes.length;
		_digest = DIGEST_PREFIX + HexFormat.of().formatHex(sha256(bytes));
	}

	/**
	 * Whether the given string is a valid skill name: 1 to {@link #MAX_NAME_LENGTH} lower-case letters,
	 * digits and hyphens, neither starting nor ending with a hyphen and without two hyphens in a row.
	 */
	public static boolean isValidName(String name) {
		return name != null && name.length() <= MAX_NAME_LENGTH && NAME_PATTERN.matcher(name).matches();
	}

	/**
	 * The URI of the file of the skill with the given name.
	 */
	public static String uri(String name) {
		return SCHEME + name + "/" + FILE_NAME;
	}

	/**
	 * The name of the skill whose file has the given URI.
	 *
	 * @return The name, or <code>null</code> if the URI is not the {@link #uri(String) URI of a skill
	 *         file}.
	 */
	public static String nameOf(String uri) {
		if (uri == null || !uri.startsWith(SCHEME) || !uri.endsWith("/" + FILE_NAME)) {
			return null;
		}
		String name = uri.substring(SCHEME.length(), uri.length() - FILE_NAME.length() - 1);
		return isValidName(name) ? name : null;
	}

	/**
	 * The name of the skill, unique among the skills of the endpoint.
	 */
	public String name() {
		return _name;
	}

	/**
	 * What the skill does and when to use it.
	 */
	public String description() {
		return _description;
	}

	/**
	 * The instructions of the skill, the Markdown after the front matter.
	 */
	public String body() {
		return _body;
	}

	/**
	 * The URI the file of the skill is served under.
	 */
	public String uri() {
		return uri(_name);
	}

	/**
	 * The front matter of the file, by key, in the order of the file.
	 */
	public Map<String, Object> frontmatter() {
		Map<String, Object> result = new LinkedHashMap<>();
		result.put(FRONTMATTER_NAME, _name);
		result.put(FRONTMATTER_DESCRIPTION, _description);
		return result;
	}

	/**
	 * The content of the file: front matter and {@link #body()}.
	 */
	public String text() {
		return _text;
	}

	/**
	 * The number of bytes of {@link #text()} in UTF-8.
	 */
	public long size() {
		return _size;
	}

	/**
	 * The SHA-256 digest of the bytes of {@link #text()} in UTF-8, as {@code sha256:} followed by 64
	 * lower-case hexadecimal digits.
	 */
	public String digest() {
		return _digest;
	}

	/**
	 * The file of the skill as resource contents.
	 */
	public McpResourceContents contents() {
		return McpResourceContents.text(uri(), MIME_TYPE, _text);
	}

	/**
	 * The hint for the {@code instructions} of the endpoint that names the given skills.
	 *
	 * <p>
	 * For a client that does not discover skills on its own: it lists every skill with the URI of its
	 * file and its description, and asks to read that file before using the tools of the skill.
	 * </p>
	 *
	 * @return The hint, <code>null</code> if there are no skills.
	 */
	public static String instructionsHint(List<McpSkill> skills) {
		if (skills.isEmpty()) {
			return null;
		}
		StringBuilder result = new StringBuilder();
		result.append("This server offers skills: instructions for working with its tools. Before you use"
			+ " the tools of a task a skill describes, read the skill's file with resources/read and follow it.");
		result.append('\n');
		for (McpSkill skill : skills) {
			result.append('\n').append("- ").append(skill.uri()).append(": ")
				.append(skill.description().replaceAll("\\s+", " "));
		}
		return result.toString();
	}

	@Override
	public String toString() {
		return uri();
	}

	private static String render(String name, String description, String body) {
		StringBuilder result = new StringBuilder();
		result.append(FRONTMATTER_FENCE).append('\n');
		result.append(FRONTMATTER_NAME).append(": ").append(name).append('\n');
		result.append(FRONTMATTER_DESCRIPTION).append(": ").append(yamlString(description)).append('\n');
		result.append(FRONTMATTER_FENCE).append('\n');
		if (!body.isEmpty()) {
			result.append('\n').append(body);
			if (!body.endsWith("\n")) {
				result.append('\n');
			}
		}
		return result.toString();
	}

	/**
	 * The given string as a double-quoted YAML scalar that reads back as the same string.
	 */
	static String yamlString(String value) {
		StringBuilder result = new StringBuilder(value.length() + 2);
		result.append('"');
		for (int index = 0, length = value.length(); index < length; index++) {
			char ch = value.charAt(index);
			switch (ch) {
				case '"' -> result.append("\\\"");
				case '\\' -> result.append("\\\\");
				case '\n' -> result.append("\\n");
				case '\r' -> result.append("\\r");
				case '\t' -> result.append("\\t");
				default -> {
					if (ch < 0x20 || ch == 0x7F || ch == 0x85 || ch == 0x2028 || ch == 0x2029 || ch == 0xFEFF) {
						result.append(String.format("\\u%04X", Integer.valueOf(ch)));
					} else {
						result.append(ch);
					}
				}
			}
		}
		result.append('"');
		return result.toString();
	}

	private static byte[] sha256(byte[] bytes) {
		try {
			return MessageDigest.getInstance(DIGEST_ALGORITHM).digest(bytes);
		} catch (NoSuchAlgorithmException ex) {
			throw new IllegalStateException("Every Java platform supports " + DIGEST_ALGORITHM + ".", ex);
		}
	}

}
