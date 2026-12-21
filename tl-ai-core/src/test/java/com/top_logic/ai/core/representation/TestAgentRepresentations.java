/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.representation;

import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.ai.core.agent.ExecutionMode;
import com.top_logic.ai.core.agent.RunSecurityBinding;
import com.top_logic.ai.core.agent.SecurityContext;
import com.top_logic.ai.core.representation.AgentRepresentations.Level;
import com.top_logic.ai.core.security.ModelSecurity;
import com.top_logic.ai.core.security.ReadFilter;
import com.top_logic.ai.tool.api.Tool;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.Logger.LogEntry;
import com.top_logic.basic.tools.CollectingLogListener;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.layout.form.model.utility.MaskedValues;
import com.top_logic.layout.provider.MetaLabelProvider;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.search.expr.config.ExprFormat;
import com.top_logic.model.search.expr.query.QueryExecutor;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.tool.boundsec.BoundCommandGroup;
import com.top_logic.util.model.ModelService;

/**
 * Tests {@link AgentRepresentations} and the TL-Script functions of
 * {@link AgentRepresentationFunctions} against the types of the test model
 * <code>test.agentrep</code>.
 */
public class TestAgentRepresentations extends BasicTestCase {

	private static final String ITEM = "test.agentrep:Item";

	private static final String SUB_ITEM = "test.agentrep:SubItem";

	private static final String OWN_ITEM = "test.agentrep:OwnItem";

	private static final String TABLE = "test.agentrep:Table";

	private static final String PART = "test.agentrep:Part";

	private static final String BROKEN = "test.agentrep:Broken";

	private static final String NAME = "name";

	private static final String NOTE = "note";

	private static final String PARTS = "parts";

	private static final ReadFilter ALL = ReadFilter.forSecurity(ModelSecurity.UNCHECKED);

	/** A representation that is a string is taken as Markdown as it is. */
	public void testStringRepresentation() {
		TLObject item = newObject(ITEM, NAME, "Alpha");

		assertEquals("Item **Alpha**", AgentRepresentations.represent(ALL, item, Level.FULL));
		assertEquals("Item Alpha", AgentRepresentations.represent(ALL, item, Level.BRIEF));
	}

	/** A specialization without a representation of its own has the one of its generalization. */
	public void testSpecializationInherits() {
		TLObject item = newObject(SUB_ITEM, NAME, "Beta");

		assertTrue(AgentRepresentations.hasRepresentation(item.tType()));
		assertEquals("Item **Beta**", AgentRepresentations.represent(ALL, item, Level.FULL));
		assertEquals("Item Beta", AgentRepresentations.represent(ALL, item, Level.BRIEF));
	}

	/**
	 * A specialization with a representation of its own has only that one: without a brief
	 * description, a list shows its label, not the brief description of the generalization.
	 */
	public void testSpecializationRedefines() {
		TLObject item = newObject(OWN_ITEM, NAME, "Gamma");

		assertEquals("Own Gamma", AgentRepresentations.represent(ALL, item, Level.FULL));
		assertNull(AgentRepresentations.represent(ALL, item, Level.BRIEF));
	}

	/**
	 * An HTML fragment becomes Markdown: the table a Markdown table, with a link of each referenced
	 * part, and a character Markdown would take for markup in a value is escaped.
	 */
	public void testHtmlRepresentation() {
		TLObject first = newObject(PART, NAME, "Bolt", NOTE, "M8 | zinc");
		TLObject second = newObject(PART, NAME, "Nut", NOTE, "M8");
		TLObject table = newObject(TABLE, NAME, "Fasteners", PARTS, List.of(first, second));

		String full = AgentRepresentations.represent(ALL, table, Level.FULL);

		assertNotNull(full);
		assertContains("## Fasteners", full);
		assertTrue("Expected a Markdown table header: " + full,
			full.matches("(?s).*\\|\\s*Part\\s*\\|\\s*Note\\s*\\|\\n\\|-+\\|-+\\|.*"));
		assertContains("[" + escaped(label(first)) + "](tl:" + ReadFilter.idOf(first) + ")", full);
		assertContains("[" + escaped(label(second)) + "](tl:" + ReadFilter.idOf(second) + ")", full);
		assertContains("M8 \\| zinc", full);
		assertFalse("No HTML must remain: " + full, full.contains("<"));

		assertEquals("**Fasteners**", AgentRepresentations.represent(ALL, table, Level.BRIEF));
	}

	/** A type without a representation has none. */
	public void testNoRepresentation() {
		TLObject part = newObject(PART, NAME, "Washer");

		assertFalse(AgentRepresentations.hasRepresentation(part.tType()));
		assertNull(AgentRepresentations.represent(ALL, part, Level.FULL));
		assertNull(AgentRepresentations.represent(ALL, part, Level.BRIEF));
	}

	/** An object the reader may not read has no representation. */
	public void testUnreadableObjectHasNoRepresentation() {
		TLObject item = newObject(ITEM, NAME, "Hidden");

		assertNull(AgentRepresentations.represent(ReadFilter.forSecurity(new DenyRead(item)), item, Level.FULL));
	}

	/** A failing expression gives no representation, so that the caller shows its generic output, and is logged. */
	public void testFailureIsLoggedAndGivesNoRepresentation() {
		TLObject broken = newObject(BROKEN);

		CollectingLogListener log = new CollectingLogListener(Set.of(com.top_logic.basic.logging.Level.WARN), true);
		String result;
		try {
			result = AgentRepresentations.represent(ALL, broken, Level.FULL);
		} finally {
			log.deactivate();
		}

		assertNull(result);
		String messages = log.getLogEntries().stream().map(LogEntry::getMessage).collect(Collectors.joining("\n"));
		assertContains(BROKEN, messages);
		assertContains(ReadFilter.idOf(broken), messages);
	}

	/** The TL-Script function computes the same representation as the tools, by level. */
	public void testRepresentationFunction() {
		TLObject item = newObject(ITEM, NAME, "Delta");

		Object full = asReader(ModelSecurity.UNCHECKED, () -> eval("x -> agentRepresentation($x)", item));
		Object brief = asReader(ModelSecurity.UNCHECKED, () -> eval("x -> agentRepresentation($x, \"brief\")", item));

		assertEquals("Item **Delta**", full);
		assertEquals("Item Delta", brief);
	}

	/** A readable object is referenced by label and identifier, in HTML as in a string. */
	public void testRefOfReadableObject() {
		TLObject part = newObject(PART, NAME, "Spring");
		String expected = "[" + escaped(label(part)) + "](tl:" + ReadFilter.idOf(part) + ")";

		Object inString = asReader(ModelSecurity.UNCHECKED, () -> eval("x -> \"see \" + agentRef($x)", part));
		assertEquals("see " + expected, inString);

		AgentReference ref = (AgentReference) asReader(ModelSecurity.UNCHECKED, () -> eval("x -> agentRef($x)", part));
		assertFalse(ref.isMasked());
		assertEquals(expected, ref.toString());
	}

	/** An object the reader may not read is masked: neither its label nor its identifier is shown. */
	public void testRefOfUnreadableObjectIsMasked() {
		TLObject part = newObject(PART, NAME, "Secret");

		AgentReference ref =
			(AgentReference) asReader(new DenyRead(part), () -> eval("x -> agentRef($x)", part));

		assertTrue(ref.isMasked());
		String text = ref.toString();
		assertFalse(text.contains(ReadFilter.idOf(part)));
		assertFalse(text.contains("Secret"));
		assertEquals(MaskedValues.placeholder(), text.replace("\\", ""));
	}

	/** A referenced object the reader may not read is masked in an HTML representation, too. */
	public void testMaskedRefInHtmlRepresentation() {
		TLObject seen = newObject(PART, NAME, "Visible");
		TLObject hidden = newObject(PART, NAME, "Invisible");
		TLObject table = newObject(TABLE, NAME, "Mixed", PARTS, List.of(seen, hidden));

		DenyRead reader = new DenyRead(hidden);
		String full = (String) asReader(reader,
			() -> AgentRepresentations.represent(ReadFilter.forSecurity(reader), table, Level.FULL));

		assertContains("[" + escaped(label(seen)) + "](tl:" + ReadFilter.idOf(seen) + ")", full);
		assertFalse(full.contains(ReadFilter.idOf(hidden)));
		assertFalse(full.contains("Invisible"));
	}

	/** An unknown level is an error of the script. */
	public void testUnknownLevel() {
		TLObject item = newObject(ITEM, NAME, "Epsilon");

		try {
			asReader(ModelSecurity.UNCHECKED, () -> eval("x -> agentRepresentation($x, \"short\")", item));
			fail("An unknown level must be refused.");
		} catch (RuntimeException expected) {
			// Expected.
		}
	}

	private static String label(TLObject obj) {
		return MetaLabelProvider.INSTANCE.getLabel(obj);
	}

	/** The given label as a Markdown link text: the test labels contain no character to escape. */
	private static String escaped(String label) {
		assertFalse(label.matches(".*[\\\\\\[\\]|*_`<>].*"));
		return label;
	}

	/** Computes the given value as a run with the given rights does. */
	private static Object asReader(ModelSecurity security, Supplier<Object> computation) {
		try (RunSecurityBinding.Binding bound = RunSecurityBinding.bind(securityContext(security))) {
			return computation.get();
		}
	}

	private static SecurityContext securityContext(ModelSecurity security) {
		return new SecurityContext() {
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
	}

	private static Object eval(String script, Object arg) {
		QueryExecutor executor;
		try {
			executor = QueryExecutor.compile(ExprFormat.INSTANCE.getValue("script", script));
		} catch (ConfigurationException ex) {
			throw new AssertionError("The test script does not parse: " + script, ex);
		}
		return executor.execute(arg);
	}

	private static TLObject newObject(String type, Object... namesAndValues) {
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			TLObject result =
				ModelService.getInstance().getFactory().createObject((TLClass) TLModelUtil.findType(type), null);
			for (int i = 0; i < namesAndValues.length; i += 2) {
				result.tUpdateByName((String) namesAndValues[i], namesAndValues[i + 1]);
			}
			tx.commit();
			return result;
		}
	}

	/** Everything except reading the given object. */
	private record DenyRead(TLObject hidden) implements ModelSecurity {

		@Override
		public boolean canDiscover(TLObject obj) {
			return canRead(obj);
		}

		@Override
		public boolean canRead(TLObject obj) {
			return !obj.equals(hidden);
		}

		@Override
		public boolean canRead(TLObject obj, TLStructuredTypePart attribute) {
			return canRead(obj);
		}

		@Override
		public boolean canWrite(TLObject obj) {
			return true;
		}

		@Override
		public boolean canWrite(TLObject obj, TLStructuredTypePart attribute) {
			return true;
		}

		@Override
		public boolean canDelete(TLObject obj) {
			return true;
		}

		@Override
		public boolean canCreate(TLClass type, TLObject context) {
			return true;
		}

		@Override
		public boolean canCreate(TLObject parent, TLStructuredTypePart compositionAttribute, TLClass type) {
			return true;
		}

		@Override
		public boolean canSetInitial(TLObject draft, TLStructuredTypePart attribute) {
			return true;
		}

		@Override
		public boolean canPerform(TLObject obj, BoundCommandGroup operation) {
			return true;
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
			ServiceTestSetup.createSetup(new TestSuite(TestAgentRepresentations.class), ModelService.Module.INSTANCE));
	}
}
