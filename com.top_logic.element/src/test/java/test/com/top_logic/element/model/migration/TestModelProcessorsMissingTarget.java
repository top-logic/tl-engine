/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.element.model.migration;

import java.util.List;
import java.util.stream.Collectors;

import junit.framework.Test;

import com.top_logic.basic.BufferingProtocol;
import com.top_logic.element.model.migration.model.AddTLClassGeneralization;
import com.top_logic.element.model.migration.model.CreateTLPropertyProcessor;
import com.top_logic.element.model.migration.model.CreateTLReferenceProcessor;
import com.top_logic.element.model.migration.model.MarkTLTypePartOverride;
import com.top_logic.element.model.migration.model.ReorderTLTypePart;
import com.top_logic.knowledge.service.migration.MigrationService;
import com.top_logic.model.migration.Util;
import com.top_logic.model.migration.data.Module;
import com.top_logic.model.migration.data.Type;
import com.top_logic.model.migration.data.TypeGeneralization;
import com.top_logic.model.migration.data.TypePart;
import com.top_logic.util.TLContext;

/**
 * Test of the model processors {@link AddTLClassGeneralization}, {@link CreateTLPropertyProcessor},
 * {@link CreateTLReferenceProcessor}, {@link MarkTLTypePartOverride} and {@link ReorderTLTypePart}
 * on a database whose stored model lacks the module or the type they change.
 *
 * <p>
 * This happens when the migrations of a module are enforced by
 * {@link MigrationService.Config#getMinimumModules()} on a database that never had the module: Each
 * processor skips its step with a warning and leaves the model unchanged. With module and type
 * present, the processors perform their change.
 * </p>
 */
@SuppressWarnings("javadoc")
public class TestModelProcessorsMissingTarget extends AbstractLinkTableMigrationTest {

	private static final String MODEL_MODULE = "test.missing.target";

	private static final String BASE_CLASS = "Base";

	private static final String TARGET_CLASS = "Target";

	private static final String BASE = MODEL_MODULE + ":" + BASE_CLASS;

	private static final String TARGET = MODEL_MODULE + ":" + TARGET_CLASS;

	private static final String NAME = "name";

	private static final String REF = "ref";

	private static final String TL_OBJECT = "tl.model:TLObject";

	private static final String TL_STRING = "tl.core:String";

	private static final String SKIPPED = " skipped: ";

	private static final String NO_MODULE = SKIPPED + "No module with name '" + MODEL_MODULE + "' found.";

	private static final String NO_TYPE = SKIPPED + "No type '" + TARGET + "' found.";

	private static final long TRUNK = TLContext.TRUNK_ID;

	/**
	 * Without the module in the stored model, each of the five processors skips its step with a
	 * warning, and neither model nor baseline change.
	 */
	public void testMissingModule() throws Exception {
		assertNull(module());
		String baseline = readBaseline();

		BufferingProtocol log = migrate(processors(migration(changeTarget())), null);

		assertSkipped(log, NO_MODULE);
		assertNull("Skipped steps created the module.", module());
		assertEquals("Skipped steps changed the model baseline.", baseline, readBaseline());
	}

	/**
	 * With the module but without the changed type in the stored model, each of the five
	 * processors skips its step with a warning, and neither model nor baseline change.
	 */
	public void testMissingType() throws Exception {
		String baseline = readBaseline();
		try {
			migrate(processors(migration("<create-module name=\"" + MODEL_MODULE + "\"/>")), null);
			String moduleBaseline = readBaseline();

			BufferingProtocol log = migrate(processors(migration(changeTarget())), null);

			assertSkipped(log, NO_TYPE);
			assertNull("Skipped steps created the type.", type(TARGET_CLASS));
			assertEquals("Skipped steps changed the model baseline.", moduleBaseline, readBaseline());
		} finally {
			deleteModule(baseline);
		}
	}

	/**
	 * With module and type present, the five processors perform their change.
	 */
	public void testPresentTarget() throws Exception {
		String baseline = readBaseline();
		try {
			migrate(processors(migration(
				"<create-module name=\"" + MODEL_MODULE + "\"/>"
					+ "<create-class name=\"" + BASE + "\" primary-generalization=\"" + TL_OBJECT + "\"/>"
					+ "<create-property name=\"" + BASE + "#" + NAME + "\" type=\"" + TL_STRING + "\"/>"
					+ "<create-class name=\"" + TARGET + "\" primary-generalization=\"" + TL_OBJECT + "\"/>")),
				null);

			BufferingProtocol log = migrate(processors(migration(changeTarget())), null);
			assertFalse("Steps skipped although module and type exist: " + log.getInfos(),
				log.getInfos().stream().anyMatch(info -> info.contains(SKIPPED)));

			Type base = type(BASE_CLASS);
			Type target = type(TARGET_CLASS);
			assertTrue("Generalization not added.",
				generalizations(target).stream().anyMatch(link -> link.getDestination().equals(base.getID())));

			TypePart name = part(target, NAME);
			TypePart ref = part(target, REF);
			assertNotNull("Property not created.", name);
			assertNotNull("Reference not created.", ref);
			assertEquals("Property not marked as override.", part(base, NAME).getID(), name.getDefinition());
			assertTrue("Reference not reordered before the property.", ref.getOrder() < name.getOrder());
		} finally {
			deleteModule(baseline);
		}
	}

	/**
	 * Deleting a reference that is an inverse one in the stored model is skipped, because it has no
	 * association of its own to delete. A repeated migration that replaces a reference by an
	 * inverse one relies on this.
	 */
	public void testDeleteReferenceReplacedByInverse() throws Exception {
		String baseline = readBaseline();
		String base = BASE + "#" + REF;
		String targets = TARGET + "#" + NAME;
		try {
			migrate(processors(migration(
				"<create-module name=\"" + MODEL_MODULE + "\"/>"
					+ "<create-class name=\"" + BASE + "\" primary-generalization=\"" + TL_OBJECT + "\"/>"
					+ "<create-class name=\"" + TARGET + "\" primary-generalization=\"" + TL_OBJECT + "\"/>"
					+ "<create-reference name=\"" + base + "\" type=\"" + TARGET + "\"/>"
					+ "<create-inverse-reference name=\"" + targets + "\" inverse-reference=\"" + base + "\"/>")),
				null);
			String moduleBaseline = readBaseline();

			BufferingProtocol log =
				migrate(processors(migration("<delete-reference name=\"" + targets + "\"/>")), null);

			assertWarning(log.getInfos(), "Reference '" + targets + "' is an inverse reference");
			assertNotNull(part(type(TARGET_CLASS), NAME));
			assertEquals(moduleBaseline, readBaseline());

			migrate(processors(migration("<delete-inverse-reference name=\"" + targets + "\"/>"
				+ "<delete-reference name=\"" + base + "\"/>")), null);
			assertNull(part(type(TARGET_CLASS), NAME));
			assertNull(part(type(BASE_CLASS), REF));
		} finally {
			deleteModule(baseline);
		}
	}

	/**
	 * The steps of the five processors changing {@link #TARGET}, as the migration of a module
	 * enforced by {@link MigrationService.Config#getMinimumModules()} does.
	 */
	private static String changeTarget() {
		return "<add-class-generalizations name=\"" + TARGET + "\">"
			+ "<generalizations><generalization type=\"" + BASE + "\"/></generalizations>"
			+ "</add-class-generalizations>"
			+ "<create-property name=\"" + TARGET + "#" + NAME + "\" type=\"" + TL_STRING + "\"/>"
			+ "<mark-override name=\"" + TARGET + "#" + NAME + "\" definition=\"" + BASE + "#" + NAME + "\"/>"
			+ "<create-reference name=\"" + TARGET + "#" + REF + "\" type=\"" + BASE + "\"/>"
			+ "<reorder-part name=\"" + TARGET + "#" + REF + "\" before=\"" + NAME + "\"/>";
	}

	/**
	 * Checks that each of the five steps of {@link #changeTarget()} logged its own warning with
	 * the given reason.
	 */
	private static void assertSkipped(BufferingProtocol log, String reason) {
		List<String> warnings = log.getInfos().stream()
			.filter(info -> info.contains(reason))
			.collect(Collectors.toList());
		assertEquals("Expected one warning per step: " + log.getInfos(), 5, warnings.size());
		assertWarning(warnings, "Adding generalizations to '" + TARGET + "'");
		assertWarning(warnings, "Creating property '" + TARGET + "#" + NAME + "'");
		assertWarning(warnings, "Marking '" + TARGET + "#" + NAME + "' as override of '" + BASE + "#" + NAME + "'");
		assertWarning(warnings, "Creating reference '" + TARGET + "#" + REF + "'");
		assertWarning(warnings, "Reordering '" + TARGET + "#" + REF + "'");
	}

	private static void assertWarning(List<String> warnings, String step) {
		assertTrue("No warning for '" + step + "': " + warnings,
			warnings.stream().anyMatch(warning -> warning.contains(step)));
	}

	private void deleteModule(String baseline) throws Exception {
		if (module() != null) {
			migrate(processors(migration("<delete-module name=\"" + MODEL_MODULE + "\"/>")), null);
		}
		storeBaseline(baseline);
	}

	private Module module() throws Exception {
		Module[] result = { null };
		migrate(noProcessor(), (context, log, connection) -> {
			result[0] = context.getSQLUtils().getTLModule(connection, TRUNK, MODEL_MODULE);
		});
		return result[0];
	}

	private Type type(String typeName) throws Exception {
		Type[] result = { null };
		migrate(noProcessor(), (context, log, connection) -> {
			result[0] = context.getSQLUtils().getTLTypeOrNull(connection, TRUNK, MODEL_MODULE, typeName);
		});
		return result[0];
	}

	private TypePart part(Type owner, String partName) throws Exception {
		TypePart[] result = { null };
		migrate(noProcessor(), (context, log, connection) -> {
			result[0] = context.getSQLUtils().getTLTypePart(connection, owner, partName);
		});
		return result[0];
	}

	private List<TypeGeneralization> generalizations(Type type) throws Exception {
		@SuppressWarnings("unchecked")
		List<TypeGeneralization>[] result = new List[1];
		migrate(noProcessor(), (context, log, connection) -> {
			Util util = context.getSQLUtils();
			result[0] = util.getGeneralizations(connection, type);
		});
		return result[0];
	}

	public static Test suite() {
		return suite(TestModelProcessorsMissingTarget.class);
	}

}
