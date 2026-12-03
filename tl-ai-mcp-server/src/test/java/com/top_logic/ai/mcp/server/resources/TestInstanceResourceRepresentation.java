/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.mcp.server.resources;

import java.io.IOException;
import java.util.List;
import java.util.Map;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.ai.core.representation.AgentRepresentation;
import com.top_logic.ai.core.security.AiToolAccessService;
import com.top_logic.ai.core.security.ReadFilter;
import com.top_logic.ai.mcp.server.authentication.McpCallerContext;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.layout.provider.MetaLabelProvider;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.model.ModelService;

import de.haumacher.msgbuf.io.StringR;
import de.haumacher.msgbuf.json.JsonReader;
import de.haumacher.msgbuf.json.JsonUtil;
import io.modelcontextprotocol.spec.McpSchema;

/**
 * Tests that {@link InstanceResource} and {@link TypeInstancesResource} use the
 * {@link AgentRepresentation} of a type.
 */
public class TestInstanceResourceRepresentation extends BasicTestCase {

	private static final String MODULE = "test.aimcp";

	private static final String NOTE = "Note";

	private static final String PLAIN = "Plain";

	private static final String NAME = "name";

	/** An object with a representation is described by its full representation instead of its attributes. */
	public void testInstanceWithRepresentation() {
		TLObject note = newObject(NOTE, "Meeting");

		Map<?, ?> resource = (Map<?, ?>) parse(readInstance(note));

		assertEquals("Note " + MetaLabelProvider.INSTANCE.getLabel(note), resource.get(InstanceResource.REPRESENTATION));
		assertEquals(NOTE, ((Map<?, ?>) resource.get("type")).get(NAME));
		assertFalse(resource.containsKey("attributes"));
	}

	/** An object without a representation is described by its attributes, as before. */
	public void testInstanceWithoutRepresentation() {
		TLObject plain = newObject(PLAIN, "Other");

		Map<?, ?> resource = (Map<?, ?>) parse(readInstance(plain));

		assertFalse(resource.containsKey(InstanceResource.REPRESENTATION));
		assertEquals("Other", ((Map<?, ?>) resource.get("attributes")).get(NAME));
	}

	/** A listing of a type with a representation carries the brief description of each instance. */
	public void testTypeInstancesWithBrief() {
		TLObject note = newObject(NOTE, "Review");

		Map<?, ?> resource = (Map<?, ?>) parse(listInstances(NOTE));

		Map<?, ?> briefs = (Map<?, ?>) resource.get(TypeInstancesResource.BRIEFS);
		assertNotNull(resource.toString(), briefs);
		assertEquals("Note: " + MetaLabelProvider.INSTANCE.getLabel(note), briefs.get(ReadFilter.idOf(note)));
		assertTrue(((List<?>) resource.get("instances")).contains(ReadFilter.idOf(note)));
	}

	/** A listing of a type without a representation has no brief descriptions. */
	public void testTypeInstancesWithoutBrief() {
		newObject(PLAIN, "Another");

		Map<?, ?> resource = (Map<?, ?>) parse(listInstances(PLAIN));

		assertFalse(resource.containsKey(TypeInstancesResource.BRIEFS));
	}

	private static String readInstance(TLObject obj) {
		McpSchema.ReadResourceRequest request =
			McpSchema.ReadResourceRequest.builder("toplogic://instance/" + ReadFilter.idOf(obj)).build();
		return contentOf(McpCallerContext.withCaller(PersonManager.getManager().getRoot(),
			() -> InstanceResource.createSpecification().readHandler().apply(null, request)));
	}

	private static String listInstances(String type) {
		McpSchema.ReadResourceRequest request = McpSchema.ReadResourceRequest
			.builder("toplogic://model/modules/" + MODULE + "/types/" + type + "/instances").build();
		return contentOf(McpCallerContext.withCaller(PersonManager.getManager().getRoot(),
			() -> TypeInstancesResource.createSpecification().readHandler().apply(null, request)));
	}

	private static String contentOf(McpSchema.ReadResourceResult result) {
		assertEquals(1, result.contents().size());
		return ((McpSchema.TextResourceContents) result.contents().get(0)).text();
	}

	private static Object parse(String json) {
		try {
			return JsonUtil.nextJsonValue(new JsonReader(new StringR(json)));
		} catch (IOException | RuntimeException ex) {
			throw new AssertionError("Not JSON: " + json, ex);
		}
	}

	private static TLObject newObject(String typeName, String name) {
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			TLObject result = ModelService.getInstance().getFactory()
				.createObject((TLClass) TLModelUtil.findType(MODULE + ":" + typeName), null);
			result.tUpdateByName(NAME, name);
			tx.commit();
			return result;
		}
	}

	/**
	 * The model with the test types, the accounts, and the tool access that the security context of
	 * an MCP request is built with.
	 */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(new TestSuite(TestInstanceResourceRepresentation.class),
				ModelService.Module.INSTANCE,
				AiToolAccessService.Module.INSTANCE));
	}
}
