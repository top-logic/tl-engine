/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.mcp.server.resources;

import java.io.IOException;
import java.util.Collection;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Set;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.ai.core.execution.model.AgentFile;
import com.top_logic.ai.core.security.ModelSecurity;
import com.top_logic.ai.core.security.ReadFilter;
import com.top_logic.ai.mcp.server.publication.McpResourceContents;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.tool.boundsec.BoundCommandGroup;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.model.ModelService;

import de.haumacher.msgbuf.io.StringR;
import de.haumacher.msgbuf.json.JsonReader;
import de.haumacher.msgbuf.json.JsonUtil;

/**
 * Tests that {@link InstanceResource} and {@link TypeInstancesResource} follow the rules of the
 * Discover right, as the tools {@code getInstance} and {@code listInstances} do.
 *
 * <p>
 * A table references a readable, a discoverable and an undiscoverable part, and its lead is the
 * undiscoverable one. The rights are a stub, because what is under test is what the resources do
 * with the answers of the read filter, not the engine's role evaluation.
 * </p>
 */
public class TestInstanceResourceDiscover extends BasicTestCase {

	private static final String MODULE = "test.aimcp";

	private static final String PLAIN = "Plain";

	private static final String TABLE = "Table";

	private static final String NAME = "name";

	private static final String NOTE = "note";

	private static final String PARTS = "parts";

	private static final String LEAD = "lead";

	private static final String ATTRIBUTES = "attributes";

	private static final String TID = "tid";

	private static final String INSTANCES = "instances";

	private static final String TOTAL_COUNT = "totalCount";

	private static final String ERROR = "error";

	private static final String SECRET = "secret plain";

	private static final String VISIBLE_NOTE = "visible note";

	private static final Map<String, Object> PLACEHOLDER = Map.of(ReadFilter.HIDDEN, Boolean.TRUE);

	private TLObject _readable;

	private TLObject _discovered;

	private TLObject _hidden;

	private TLObject _table;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_readable = newObject(PLAIN, NAME, "readable plain");
		_discovered = newObject(PLAIN, NAME, "discovered plain", NOTE, VISIBLE_NOTE);
		_hidden = newObject(PLAIN, NAME, SECRET, NOTE, "secret note");
		_table = newObject(TABLE, NAME, "table", PARTS, List.of(_readable, _discovered, _hidden), LEAD, _hidden);
	}

	/**
	 * A reference to a readable, a discoverable and an undiscoverable object holds, in the stored
	 * order, two identities and the placeholder; a single reference to the undiscoverable one is the
	 * placeholder; and nothing of the hidden object appears.
	 */
	public void testInstanceKeepsHiddenElementAsPlaceholder() {
		String resource = readInstance(_table);
		Map<?, ?> attributes = (Map<?, ?>) ((Map<?, ?>) parse(resource)).get(ATTRIBUTES);
		List<?> parts = (List<?>) attributes.get(PARTS);

		assertEquals(resource, 3, parts.size());
		assertEquals(ReadFilter.idOf(_readable), ((Map<?, ?>) parts.get(0)).get(ReadFilter.TID));
		Map<?, ?> discovered = (Map<?, ?>) parts.get(1);
		assertEquals(ReadFilter.idOf(_discovered), discovered.get(ReadFilter.TID));
		assertNotNull(resource, discovered.get(ReadFilter.DISPLAY));
		assertEquals(PLACEHOLDER, parts.get(2));
		assertEquals(PLACEHOLDER, attributes.get(LEAD));
		assertNoSignOfHidden(resource);
	}

	/**
	 * An object the account may discover but not read is described with its identity and exactly the
	 * attribute it may read.
	 */
	public void testDiscoverableInstanceHasItsReadableAttributes() {
		String resource = readInstance(_discovered);
		Map<?, ?> instance = (Map<?, ?>) parse(resource);

		assertEquals(ReadFilter.idOf(_discovered), instance.get(TID));
		assertEquals(resource, Map.of(NOTE, VISIBLE_NOTE), instance.get(ATTRIBUTES));
	}

	/** An object the account may not discover is answered like a TID that names nothing. */
	public void testHiddenInstanceIsLikeAnUnknownTid() {
		String hiddenId = ReadFilter.idOf(_hidden);
		String unknownId = hiddenId.replaceAll("[0-9]+$", "999999999");
		assertFalse(unknownId, hiddenId.equals(unknownId));

		String hidden = read(InstanceResource::read, "toplogic://instance/" + hiddenId);
		String unknown = read(InstanceResource::read, "toplogic://instance/" + unknownId);

		assertNotNull(hidden, ((Map<?, ?>) parse(hidden)).get(ERROR));
		assertEquals(unknown.replace(unknownId, "<id>"), hidden.replace(hiddenId, "<id>"));
		assertFalse(hidden, hidden.contains(SECRET));
	}

	/** A file whose time has passed is answered like a TID that names nothing, before it is deleted. */
	public void testExpiredFileIsLikeAnUnknownTid() {
		AgentFile expired;
		AgentFile valid;
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			Person owner = PersonManager.getManager().getRoot();
			expired = AgentFile.create(owner, "expired.txt", null, new Date(System.currentTimeMillis() - 1));
			valid = AgentFile.create(owner, "valid.txt", null, null);
			tx.commit();
		}
		String expiredId = ReadFilter.idOf(expired);
		String unknownId = expiredId.replaceAll("[0-9]+$", "999999999");

		String answer = read(InstanceResource::read, ModelSecurity.UNCHECKED, "toplogic://instance/" + expiredId);
		String unknown = read(InstanceResource::read, ModelSecurity.UNCHECKED, "toplogic://instance/" + unknownId);
		String found = read(InstanceResource::read, ModelSecurity.UNCHECKED,
			"toplogic://instance/" + ReadFilter.idOf(valid));

		assertEquals(unknown.replace(unknownId, "<id>"), answer.replace(expiredId, "<id>"));
		assertTrue(found, found.contains("valid.txt"));
	}

	/**
	 * A listing has the discoverable instances and counts them, and leaves out the undiscoverable
	 * one.
	 */
	public void testTypeInstancesListDiscoverableObjects() {
		String resource = read(TypeInstancesResource::read,
			"toplogic://model/modules/" + MODULE + "/types/" + PLAIN + "/instances");
		Map<?, ?> listing = (Map<?, ?>) parse(resource);

		assertEquals(resource, List.of(ReadFilter.idOf(_readable), ReadFilter.idOf(_discovered)),
			listing.get(INSTANCES));
		assertEquals(resource, 2, ((Number) listing.get(TOTAL_COUNT)).intValue());
		assertNoSignOfHidden(resource);
	}

	/** A listing of the table type for an account that may discover no table is empty, and says so. */
	public void testTypeInstancesWithoutDiscoverableObjectIsEmpty() {
		String resource = read(TypeInstancesResource::read, new Rights(Set.of(), Set.of(), Set.of()),
			"toplogic://model/modules/" + MODULE + "/types/" + TABLE + "/instances");
		Map<?, ?> listing = (Map<?, ?>) parse(resource);

		assertEquals(resource, List.of(), listing.get(INSTANCES));
		assertEquals(resource, 0, ((Number) listing.get(TOTAL_COUNT)).intValue());
		assertFalse(resource, resource.contains(ReadFilter.idOf(_table)));
	}

	private void assertNoSignOfHidden(String resource) {
		assertFalse(resource, resource.contains(ReadFilter.idOf(_hidden)));
		assertFalse(resource, resource.contains(SECRET));
	}

	private String readInstance(TLObject obj) {
		return read(InstanceResource::read, "toplogic://instance/" + ReadFilter.idOf(obj));
	}

	/** {@link #read(Reader, ModelSecurity, String)} with the {@link #rights()} of the scenario. */
	private String read(Reader reader, String uri) {
		return read(reader, rights(), uri);
	}

	/**
	 * Reads the resource with the given URI through the given reader with the given rights, in the
	 * context of the root account - whose own rights the stub replaces.
	 */
	private static String read(Reader reader, ModelSecurity rights, String uri) {
		ReadFilter filter = ReadFilter.forSecurity(rights);
		List<McpResourceContents> contents = TLContextManager.inPersonContext(PersonManager.getManager().getRoot(),
			() -> reader.read(filter, uri));
		assertEquals(1, contents.size());
		return ((McpResourceContents.Text) contents.get(0)).text();
	}

	/** Reads the table and the readable part, discovers the other part and reads its note. */
	private ModelSecurity rights() {
		return new Rights(Set.of(_table, _readable), Set.of(_discovered), Set.of(NOTE));
	}

	/** A package-private resource reader taking the read filter of the calling account. */
	private interface Reader {
		List<McpResourceContents> read(ReadFilter filter, String uri);
	}

	private static Object parse(String json) {
		try {
			return JsonUtil.nextJsonValue(new JsonReader(new StringR(json)));
		} catch (IOException | RuntimeException ex) {
			throw new AssertionError("Not JSON: " + json, ex);
		}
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
		public boolean canRead(TLObject obj, TLStructuredTypePart attribute) {
			return canRead(obj) || (canDiscover(obj) && attributes.contains(attribute.getName()));
		}

		@Override
		public boolean canWrite(TLObject obj) {
			return false;
		}

		@Override
		public boolean canWrite(TLObject obj, TLStructuredTypePart attribute) {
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
		public boolean canCreate(TLObject parent, TLStructuredTypePart compositionAttribute, TLClass type) {
			return false;
		}

		@Override
		public boolean canSetInitial(TLObject draft, TLStructuredTypePart attribute) {
			return false;
		}

		@Override
		public boolean canPerform(TLObject obj, BoundCommandGroup operation) {
			return false;
		}

		@Override
		public <T extends TLObject> List<T> filterReadable(Collection<T> objects) {
			return objects.stream().filter(this::canRead).toList();
		}

		@Override
		public Set<TLClass> accessibleTypes(BoundCommandGroup operation) {
			return Set.of();
		}
	}

	/**
	 * The model with the test types, and the accounts.
	 */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(new TestSuite(TestInstanceResourceDiscover.class),
				ModelService.Module.INSTANCE));
	}
}
