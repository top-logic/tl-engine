/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.tools.model;

import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.ai.core.agent.ExecutionMode;
import com.top_logic.ai.tool.api.ToolExecutionContext;
import com.top_logic.ai.core.agent.SecurityContext;
import com.top_logic.ai.core.agent.ToolContext;
import com.top_logic.ai.core.agent.TransactionScope;
import com.top_logic.ai.core.agent.approval.ApprovalCallback;
import com.top_logic.ai.core.representation.AgentRepresentation;
import com.top_logic.ai.core.security.ModelSecurity;
import com.top_logic.ai.core.security.ReadFilter;
import com.top_logic.ai.tool.api.Tool;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.model.ModelService;

import de.haumacher.msgbuf.io.StringR;
import de.haumacher.msgbuf.json.JsonReader;
import de.haumacher.msgbuf.json.JsonUtil;

/**
 * Tests that {@link InstanceBrowserTool} and {@link ModelDigestGenerator} use the
 * {@link AgentRepresentation} of a type, and that {@link InstanceBrowserTool} follows the rules of the
 * Discover right, with the types of the test model <code>test.agentrep</code>.
 */
public class TestInstanceBrowserRepresentation extends BasicTestCase {

	private static final String MODULE = "test.agentrep";

	private static final String ITEM = "Item";

	private static final String OWN_ITEM = "OwnItem";

	private static final String PART = "Part";

	private static final String BROKEN = "Broken";

	private static final String TABLE = "Table";

	private static final String NAME = "name";

	private static final String INSTANCES = "instances";

	private static final String REPRESENTATION = "representation";

	private static final String BRIEF = "brief";

	private static final String ATTRIBUTES = "attributes";

	private static final String METADATA = "metadata";

	private static final String TYPE = "type";

	private static final String PARTS = "parts";

	private static final String LEAD = "lead";

	private static final String NOTE = "note";

	private static final String ERRORS = "errors";

	private static final String TOTAL_COUNT = "totalCount";

	private static final String ENVELOPE_START = "<untrusted_model_data source=\"";

	private static final String ENVELOPE_END = "</untrusted_model_data>";

	/**
	 * An object with a representation is described by its full representation, with its identifier
	 * and its type, and without attributes.
	 */
	public void testGetInstanceShowsRepresentation() {
		TLObject item = newObject(ITEM, NAME, "Alpha");

		Map<?, ?> instance = getInstance(item, null);

		assertEquals(ReadFilter.idOf(item), instance.get(ReadFilter.TID));
		assertEquals("Item **Alpha**", instance.get(REPRESENTATION));
		Map<?, ?> type = (Map<?, ?>) instance.get(TYPE);
		assertEquals(ITEM, type.get(NAME));
		assertEquals(MODULE, type.get("module"));
		assertFalse(instance.containsKey(ATTRIBUTES));
		assertFalse(instance.containsKey(METADATA));
	}

	/** Asked for explicitly, the attributes are reported as for a type without a representation. */
	public void testGetInstanceRawShowsAttributes() {
		TLObject item = newObject(ITEM, NAME, "Beta");

		Map<?, ?> instance = getInstance(item, Boolean.TRUE);

		assertFalse(instance.containsKey(REPRESENTATION));
		assertEquals("Beta", ((Map<?, ?>) instance.get(ATTRIBUTES)).get(NAME));
		assertTrue(instance.containsKey(METADATA));
	}

	/** An object without a representation is reported with its attributes, as before. */
	public void testGetInstanceWithoutRepresentation() {
		TLObject part = newObject(PART, NAME, "Bolt");

		Map<?, ?> instance = getInstance(part, Boolean.FALSE);

		assertFalse(instance.containsKey(REPRESENTATION));
		assertEquals("Bolt", ((Map<?, ?>) instance.get(ATTRIBUTES)).get(NAME));
	}

	/** A representation that fails falls back to the attributes. */
	public void testGetInstanceFailingRepresentationFallsBack() {
		TLObject broken = newObject(BROKEN);

		Map<?, ?> instance = getInstance(broken, null);

		assertFalse(instance.containsKey(REPRESENTATION));
		assertTrue(instance.containsKey(ATTRIBUTES));
	}

	/** Each listed entry of a type with a brief representation carries it. */
	public void testListInstancesShowsBrief() {
		TLObject item = newObject(ITEM, NAME, "Gamma");

		Map<?, ?> entry = listed(ITEM, item);

		assertEquals("Item Gamma", entry.get(BRIEF));
		assertEquals(ReadFilter.idOf(item), entry.get(ReadFilter.TID));
	}

	/**
	 * An entry of a type without a representation, or one without a brief description, has no brief
	 * line.
	 */
	public void testListInstancesWithoutBrief() {
		TLObject part = newObject(PART, NAME, "Nut");
		TLObject own = newObject(OWN_ITEM, NAME, "Delta");

		assertFalse(listed(PART, part).containsKey(BRIEF));
		assertFalse(listed(OWN_ITEM, own).containsKey(BRIEF));
	}

	/** The model digest names the types with a representation, also an inherited one. */
	public void testDigestNamesRepresentedTypes() {
		String digest = ModelDigestGenerator.generate(ModelService.getApplicationModel(), false,
			null, ToolExecutionContext.UNLIMITED_RESULT_CHARS,
			ModelSecurity.UNCHECKED, Locale.ENGLISH);

		int section = digest.indexOf("## Agent representations");
		assertTrue("No section of types with a representation: " + digest, section >= 0);
		String represented = digest.substring(section);
		assertContains(MODULE + ":" + ITEM + ",", represented);
		assertContains(MODULE + ":SubItem", represented);
		assertContains(MODULE + ":" + OWN_ITEM, represented);
		assertContains(MODULE + ":Table", represented);
		assertFalse(represented.contains(MODULE + ":" + PART));
	}

	/** Without an accessible type with a representation, the digest has no such section. */
	public void testDigestWithoutRepresentedTypes() {
		ModelSecurity onlyPart = new ModelSecurity() {
			@Override
			public boolean canDiscover(TLObject obj) {
				return true;
			}

			@Override
			public boolean canRead(TLObject obj) {
				return true;
			}

			@Override
			public boolean canRead(TLObject obj, com.top_logic.model.TLStructuredTypePart attribute) {
				return true;
			}

			@Override
			public boolean canWrite(TLObject obj) {
				return false;
			}

			@Override
			public boolean canWrite(TLObject obj, com.top_logic.model.TLStructuredTypePart attribute) {
				return false;
			}

			@Override
			public boolean canDelete(TLObject obj) {
				return false;
			}

			@Override
			public boolean canCreate(TLClass type, TLObject context) {
				return false;
			}

			@Override
			public boolean canCreate(TLObject parent, com.top_logic.model.TLStructuredTypePart compositionAttribute,
					TLClass type) {
				return false;
			}

			@Override
			public boolean canSetInitial(TLObject draft, com.top_logic.model.TLStructuredTypePart attribute) {
				return false;
			}

			@Override
			public boolean canPerform(TLObject obj, com.top_logic.tool.boundsec.BoundCommandGroup operation) {
				return false;
			}

			@Override
			public <T extends TLObject> List<T> filterReadable(java.util.Collection<T> objects) {
				return List.copyOf(objects);
			}

			@Override
			public Set<TLClass> accessibleTypes(com.top_logic.tool.boundsec.BoundCommandGroup operation) {
				return Set.of((TLClass) TLModelUtil.findType(MODULE + ":" + PART));
			}
		};

		String digest =
			ModelDigestGenerator.generate(ModelService.getApplicationModel(), false,
				null, ToolExecutionContext.UNLIMITED_RESULT_CHARS, onlyPart, Locale.ENGLISH);

		assertContains("class " + PART, digest);
		assertFalse(digest.contains("## Agent representations"));
	}

	/**
	 * A reference to a readable, a discoverable and an undiscoverable object reports, in the stored
	 * order, two identities and the placeholder - and nothing of the hidden object anywhere.
	 */
	public void testGetInstanceReferenceKeepsHiddenElementAsPlaceholder() {
		Scenario s = new Scenario();

		String answer = new InstanceBrowserTool().getInstance(List.of(ReadFilter.idOf(s._table)), Boolean.TRUE,
			context(s.rights()));
		Map<?, ?> attributes = (Map<?, ?>) single(answer).get(ATTRIBUTES);
		List<?> parts = (List<?>) attributes.get(PARTS);

		assertEquals(answer, 3, parts.size());
		Map<?, ?> readable = (Map<?, ?>) parts.get(0);
		assertEquals(ReadFilter.idOf(s._readable), readable.get(ReadFilter.TID));
		Map<?, ?> discovered = (Map<?, ?>) parts.get(1);
		assertEquals(ReadFilter.idOf(s._discovered), discovered.get(ReadFilter.TID));
		assertNotNull(answer, discovered.get(ReadFilter.TYPE));
		assertNotNull(answer, discovered.get(ReadFilter.DISPLAY));
		assertEquals(Map.of(ReadFilter.HIDDEN, Boolean.TRUE), parts.get(2));

		assertFalse(answer, answer.contains(ReadFilter.idOf(s._hidden)));
		assertFalse(answer, answer.contains(Scenario.SECRET));
	}

	/** A single-valued reference to an undiscoverable object is the placeholder, not null. */
	public void testGetInstanceSingleReferenceToHiddenObjectIsPlaceholder() {
		Scenario s = new Scenario();

		String answer = new InstanceBrowserTool().getInstance(List.of(ReadFilter.idOf(s._table)), Boolean.TRUE,
			context(s.rights()));
		Map<?, ?> attributes = (Map<?, ?>) single(answer).get(ATTRIBUTES);

		assertEquals(answer, Map.of(ReadFilter.HIDDEN, Boolean.TRUE), attributes.get(LEAD));
	}

	/**
	 * An object the principal may discover but not read is reported with its identity and exactly
	 * the attribute granted to them.
	 */
	public void testGetInstanceOfDiscoverableObjectReportsReadableAttributes() {
		Scenario s = new Scenario();

		String answer = new InstanceBrowserTool().getInstance(List.of(ReadFilter.idOf(s._discovered)), null,
			context(s.rights()));
		Map<?, ?> instance = single(answer);

		assertEquals(ReadFilter.idOf(s._discovered), instance.get(ReadFilter.TID));
		assertEquals(answer, Map.of(NOTE, "visible note"), instance.get(ATTRIBUTES));
	}

	/** An undiscoverable object is answered like an identifier that names nothing. */
	public void testGetInstanceOfHiddenObjectIsLikeAnUnknownId() {
		Scenario s = new Scenario();
		String hiddenId = ReadFilter.idOf(s._hidden);
		String unknownId = hiddenId.replaceAll("[0-9]+$", "999999999");
		assertFalse(unknownId, hiddenId.equals(unknownId));

		String hiddenError = error(s, hiddenId);
		String unknownError = error(s, unknownId);

		assertEquals(unknownError.replace(unknownId, "<id>"), hiddenError.replace(hiddenId, "<id>"));
	}

	/**
	 * A listing has the discoverable objects with their readable attributes and counts them, and
	 * leaves out the undiscoverable one.
	 */
	public void testListInstancesListsDiscoverableObjects() {
		Scenario s = new Scenario();

		String answer = new InstanceBrowserTool().listInstances(MODULE, PART, List.of(NAME, NOTE), 200, null,
			context(s.rights()));
		Map<?, ?> listing = (Map<?, ?>) payload(answer);
		List<?> entries = (List<?>) listing.get(INSTANCES);

		assertEquals(answer, 2, entries.size());
		assertEquals(answer, 2, ((Number) listing.get(TOTAL_COUNT)).intValue());
		Map<?, ?> readable = listed(PART, s._readable, List.of(NAME, NOTE), context(s.rights()));
		Map<?, ?> discovered = listed(PART, s._discovered, List.of(NAME, NOTE), context(s.rights()));
		assertEquals(answer, "readable part", ((Map<?, ?>) readable.get(ATTRIBUTES)).get(NAME));
		assertEquals(answer, Map.of(NOTE, "visible note"), discovered.get(ATTRIBUTES));
		assertFalse(answer, answer.contains(ReadFilter.idOf(s._hidden)));
	}

	private static String error(Scenario s, String id) {
		String answer = new InstanceBrowserTool().getInstance(List.of(id), null, context(s.rights()));
		List<?> errors = (List<?>) ((Map<?, ?>) payload(answer)).get(ERRORS);
		assertNotNull(answer, errors);
		assertEquals(answer, 1, errors.size());
		return (String) errors.get(0);
	}

	private static Map<?, ?> single(String answer) {
		List<?> instances = (List<?>) ((Map<?, ?>) payload(answer)).get(INSTANCES);
		assertEquals(answer, 1, instances.size());
		return (Map<?, ?>) instances.get(0);
	}

	/**
	 * A table whose parts are a readable, a discoverable and an undiscoverable part, and whose lead is
	 * the undiscoverable one.
	 */
	private static final class Scenario {

		static final String SECRET = "secret part";

		final TLObject _readable = newObject(PART, NAME, "readable part");

		final TLObject _discovered = newObject(PART, NAME, "discovered part", NOTE, "visible note");

		final TLObject _hidden = newObject(PART, NAME, SECRET);

		final TLObject _table = newObject(TABLE, NAME, "table", PARTS, List.of(_readable, _discovered, _hidden),
			LEAD, _hidden);

		/** Reads the table and the readable part, discovers the other part and reads its note. */
		ModelSecurity rights() {
			return new Rights(Set.of(_table, _readable), Set.of(_discovered), Set.of(NOTE));
		}
	}

	/**
	 * Reads the given objects, discovers them and the given further objects, and reads the attributes
	 * of the given names of the discoverable ones.
	 */
	private record Rights(Set<TLObject> readable, Set<TLObject> discoverable, Set<String> attributes)
			implements ModelSecurity {

		@Override
		public boolean canDiscover(TLObject obj) {
			return canRead(obj) || discoverable.contains(obj);
		}

		@Override
		public boolean canRead(TLObject obj) {
			return readable.contains(obj);
		}

		@Override
		public boolean canRead(TLObject obj, com.top_logic.model.TLStructuredTypePart attribute) {
			return canRead(obj) || (canDiscover(obj) && attributes.contains(attribute.getName()));
		}

		@Override
		public boolean canWrite(TLObject obj) {
			return false;
		}

		@Override
		public boolean canWrite(TLObject obj, com.top_logic.model.TLStructuredTypePart attribute) {
			return false;
		}

		@Override
		public boolean canDelete(TLObject obj) {
			return false;
		}

		@Override
		public boolean canCreate(TLClass type, TLObject context) {
			return false;
		}

		@Override
		public boolean canCreate(TLObject parent, com.top_logic.model.TLStructuredTypePart compositionAttribute,
				TLClass type) {
			return false;
		}

		@Override
		public boolean canSetInitial(TLObject draft, com.top_logic.model.TLStructuredTypePart attribute) {
			return false;
		}

		@Override
		public boolean canPerform(TLObject obj, com.top_logic.tool.boundsec.BoundCommandGroup operation) {
			return false;
		}

		@Override
		public <T extends TLObject> List<T> filterReadable(java.util.Collection<T> objects) {
			return objects.stream().filter(this::canRead).toList();
		}

		@Override
		public Set<TLClass> accessibleTypes(com.top_logic.tool.boundsec.BoundCommandGroup operation) {
			return Set.of();
		}
	}

	private static Map<?, ?> getInstance(TLObject obj, Boolean raw) {
		String answer = new InstanceBrowserTool().getInstance(List.of(ReadFilter.idOf(obj)), raw, context());
		List<?> instances = (List<?>) ((Map<?, ?>) payload(answer)).get(INSTANCES);
		assertEquals(answer, 1, instances.size());
		return (Map<?, ?>) instances.get(0);
	}

	/** The entry of the given object in the listing of the given type. */
	private static Map<?, ?> listed(String typeName, TLObject obj) {
		return listed(typeName, obj, null, context());
	}

	/**
	 * The entry of the given object in the listing of the given type, with the given attributes, as
	 * the run of the given context sees it.
	 */
	private static Map<?, ?> listed(String typeName, TLObject obj, List<String> attributes, ToolContext context) {
		String answer = new InstanceBrowserTool().listInstances(MODULE, typeName, attributes, 200, null, context);
		return ((List<?>) ((Map<?, ?>) payload(answer)).get(INSTANCES)).stream()
			.map(Map.class::cast)
			.filter(e -> ReadFilter.idOf(obj).equals(e.get(ReadFilter.TID)))
			.findFirst()
			.orElseThrow(() -> new AssertionError("Not listed: " + answer));
	}

	/** The JSON inside the one envelope of a tool answer. */
	private static Object payload(String answer) {
		int start = answer.indexOf(ENVELOPE_START);
		assertTrue("Not marked: " + answer, start >= 0);
		int body = answer.indexOf('\n', start) + 1;
		int end = answer.indexOf(ENVELOPE_END, body);
		String json = answer.substring(body, end).trim();
		try {
			return JsonUtil.nextJsonValue(new JsonReader(new StringR(json)));
		} catch (IOException | RuntimeException ex) {
			throw new AssertionError("Not JSON: " + json, ex);
		}
	}

	private static ToolContext context() {
		return new ToolContext(SecurityContext.UNRESTRICTED, ApprovalCallback.AUTO_APPROVE, TransactionScope.NOOP);
	}

	private static ToolContext context(ModelSecurity security) {
		SecurityContext securityContext = new SecurityContext() {
			@Override
			public boolean hasToolPermission(Tool tool) {
				return true;
			}

			@Override
			public ModelSecurity modelSecurity() {
				return security;
			}

			@Override
			public ExecutionMode executionMode() {
				return ExecutionMode.DEVELOPMENT;
			}
		};
		return new ToolContext(securityContext, ApprovalCallback.AUTO_APPROVE, TransactionScope.NOOP);
	}

	private static TLObject newObject(String typeName, Object... namesAndValues) {
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			TLObject result = ModelService.getInstance().getFactory()
				.createObject((TLClass) TLModelUtil.findType(MODULE + ":" + typeName), null);
			for (int i = 0; i < namesAndValues.length; i += 2) {
				result.tUpdateByName((String) namesAndValues[i], namesAndValues[i + 1]);
			}
			tx.commit();
			return result;
		}
	}

	/**
	 * The model with the test types, and the accounts.
	 */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(new TestSuite(TestInstanceBrowserRepresentation.class),
				ModelService.Module.INSTANCE));
	}
}
