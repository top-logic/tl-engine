/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.agent.approval;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import junit.framework.TestCase;

import com.top_logic.ai.core.agent.approval.ElicitationField.Kind;
import com.top_logic.basic.util.ResKey;

/**
 * Tests {@link ElicitationForm} and {@link ElicitationRequest}: which questions of an MCP server a
 * person is shown, and which values go back to the server.
 */
public class TestElicitationForm extends TestCase {

	private static final String SECRET = "value-of-the-person";

	private static final ResKey LABEL = ResKey.text("Service");

	/** Each type of field the protocol knows is read with its limits. */
	public void testFields() {
		ElicitationForm form = form(Map.of(
			"text", Map.of("type", "string", "title", "Text", "minLength", 2, "default", "ab"),
			"choice", Map.of("type", "string", "enum", List.of("a", "b"), "enumNames", List.of("A", "B")),
			"titled", Map.of("type", "string", "oneOf", List.of(Map.of("const", "x", "title", "X"))),
			"choices", Map.of("type", "array", "items", Map.of("type", "string", "enum", List.of("a", "b"))),
			"whole", Map.of("type", "integer"),
			"number", Map.of("type", "number", "default", "no number"),
			"flag", Map.of("type", "boolean", "default", true)), "text");

		assertEquals(Kind.TEXT, field(form, "text").kind());
		assertEquals("Text", field(form, "text").title());
		assertEquals("ab", field(form, "text").defaultValue());
		assertTrue(field(form, "text").required());
		assertEquals(Kind.CHOICE, field(form, "choice").kind());
		assertEquals("B", field(form, "choice").options().get(1).label());
		assertEquals("X", field(form, "titled").options().get(0).label());
		assertEquals(Kind.CHOICES, field(form, "choices").kind());
		assertEquals(Kind.INTEGER, field(form, "whole").kind());
		assertFalse(field(form, "whole").required());
		assertEquals(Kind.NUMBER, field(form, "number").kind());
		assertNull("A default that is no value of the field.", field(form, "number").defaultValue());
		assertEquals(Boolean.TRUE, field(form, "flag").defaultValue());
		assertEquals("Consent only.", List.of(), ElicitationForm.parse(Map.of("type", "object")).fields());
	}

	/** A schema that is no form of the protocol is refused as a whole. */
	public void testForeignSchemas() {
		assertRefused(Map.of("type", "array"));
		assertRefused(schema(Map.of("nested", Map.of("type", "object"))));
		assertRefused(schema(Map.of("reference", Map.of("$ref", "https://example.com/schema"))));
		assertRefused(schema(Map.of("list", Map.of("type", "array", "items", Map.of("type", "string")))));
		assertRefused(schema(Map.of("empty", Map.of("type", "string", "enum", List.of()))));
		Map<String, Object> many = new LinkedHashMap<>();
		for (int n = 0; n < 101; n++) {
			many.put("f" + n, Map.of("type", "string"));
		}
		assertRefused(schema(many));
	}

	/** The values reach the server in the types of its schema. */
	public void testValuesInTheTypesOfTheSchema() {
		ElicitationForm form = form(Map.of(
			"whole", Map.of("type", "integer"),
			"number", Map.of("type", "number"),
			"flag", Map.of("type", "boolean"),
			"choices", Map.of("type", "array", "items", Map.of("type", "string", "enum", List.of("a", "b"))),
			"open", Map.of("type", "string")));
		Map<String, Object> answer = new LinkedHashMap<>();

		assertEquals(Map.of(), form.read(Map.of("whole", "3", "number", "2.5", "flag", true,
			"choices", List.of("b"), "open", "", "unknown", SECRET), answer));

		assertEquals(Set.of("whole", "number", "flag", "choices"), answer.keySet());
		assertEquals(3, ((Number) answer.get("whole")).intValue());
		assertEquals(0, new BigDecimal("2.5").compareTo(new BigDecimal(answer.get("number").toString())));
		assertEquals(Boolean.TRUE, answer.get("flag"));
		assertEquals(List.of("b"), answer.get("choices"));
	}

	/** Each rule of the schema is checked before anything is sent. */
	public void testInvalidValues() {
		assertInvalid(Map.of("type", "string", "minLength", 3), "ab");
		assertInvalid(Map.of("type", "string", "maxLength", 1), "ab");
		assertInvalid(Map.of("type", "string", "format", "email"), "nobody");
		assertInvalid(Map.of("type", "string", "format", "uri"), "no address");
		assertInvalid(Map.of("type", "string", "format", "date"), "31.12.2026");
		assertInvalid(Map.of("type", "string", "format", "date-time"), "2026-12-31");
		assertInvalid(Map.of("type", "string", "pattern", "^[A-Z]+$"), "abc");
		assertInvalid(Map.of("type", "string", "enum", List.of("a")), "b");
		assertInvalid(Map.of("type", "integer"), "1.5");
		assertInvalid(Map.of("type", "integer", "maximum", 5), 6);
		assertInvalid(Map.of("type", "number", "minimum", 0), "-1");
		assertInvalid(Map.of("type", "number"), "1e999999999");
		assertInvalid(Map.of("type", "boolean"), "maybe");
		assertInvalid(Map.of("type", "string"), List.of("a"));
		Map<String, Object> choices = Map.of("type", "array", "minItems", 1, "maxItems", 1, "items",
			Map.of("type", "string", "enum", List.of("a", "b")));
		assertEquals("A choice that must have a value.", Set.of("f"),
			form(Map.of("f", choices), "f").read(Map.of("f", List.of()), new LinkedHashMap<>()).keySet());
		assertInvalid(choices, List.of("a", "b"));
		assertInvalid(choices, List.of("c"));

		assertEquals(Set.of("must"), form(Map.of("must", Map.of("type", "string")), "must")
			.read(Map.of(), new LinkedHashMap<>()).keySet());
	}

	/** A pattern of the server cannot keep the application busy. */
	public void testEndlessPattern() {
		long start = System.nanoTime();
		form(Map.of("f", Map.of("type", "string", "pattern", "^(a+)+$"))).read(Map.of("f", "a".repeat(60) + "!"),
			new LinkedHashMap<>());
		assertTrue("The check takes too long.", System.nanoTime() - start < 5_000_000_000L);
	}

	/** Only https addresses are opened, and http for the own computer. */
	public void testAllowedAddresses() {
		assertTrue(ElicitationRequest.isAllowedAddress("https://example.com/pay?x=1"));
		assertTrue(ElicitationRequest.isAllowedAddress("http://localhost:8080/pay"));
		for (String address : List.of("http://example.com/", "http://localhost.example.com/", "javascript:alert(1)",
			"data:text/html,x", "file:///etc/passwd", "ftp://localhost/x", "//example.com", "https:///x",
			"https://exa mple.com", "")) {
			assertFalse(address, ElicitationRequest.isAllowedAddress(address));
			try {
				ElicitationRequest.url("s", LABEL, "Open", address);
				fail("Accepted: " + address);
			} catch (IllegalArgumentException expected) {
				// Refused.
			}
		}
	}

	/** Invalid values do not answer a question, and no text of the question shows the values. */
	public void testAnswerOfTheRequest() {
		ElicitationRequest request = ElicitationRequest.form("server", LABEL, "What?",
			form(Map.of("f", Map.of("type", "string", "minLength", 5)), "f"));
		try {
			request.accept(Map.of("f", "x"));
			fail("The value is too short.");
		} catch (IllegalArgumentException expected) {
			assertNull(request.getResponse());
			assertNull(request.getContent());
		}

		request.accept(Map.of("f", SECRET));

		assertEquals(ElicitationRequest.ACCEPTED, request.getResponse());
		assertEquals(Map.of("f", SECRET), request.getContent());
		assertFalse(request.toString().contains(SECRET));

		request.decline();
		assertNull("A declined question has no values.", request.getContent());
	}

	private static void assertInvalid(Map<String, Object> field, Object value) {
		Map<String, Object> answer = new LinkedHashMap<>();
		assertEquals(field + ": " + value, Set.of("f"),
			form(Map.of("f", field)).read(Map.of("f", value), answer).keySet());
		assertEquals("No invalid value in the answer.", Map.of(), answer);
	}

	private static void assertRefused(Map<String, Object> schema) {
		try {
			ElicitationForm.parse(schema);
			fail("Accepted: " + schema);
		} catch (IllegalArgumentException expected) {
			// Refused.
		}
	}

	private static ElicitationField field(ElicitationForm form, String name) {
		return form.fields().stream().filter(field -> field.name().equals(name)).findFirst().get();
	}

	private static ElicitationForm form(Map<String, Object> fields, String... required) {
		return ElicitationForm.parse(schema(fields, required));
	}

	private static Map<String, Object> schema(Map<String, Object> fields, String... required) {
		return Map.of("type", "object", "properties", fields, "required", List.of(required));
	}

}
