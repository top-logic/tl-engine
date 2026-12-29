/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.element.model.migration;

import java.util.ArrayList;
import java.util.List;

import junit.framework.Test;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

import com.top_logic.basic.BufferingProtocol;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.basic.xml.DOMUtil;
import com.top_logic.element.model.migration.model.MigrationUtils;
import com.top_logic.knowledge.service.migration.MigrationConfig;
import com.top_logic.knowledge.service.migration.MigrationContext;
import com.top_logic.knowledge.service.migration.MigrationProcessor;
import com.top_logic.knowledge.service.migration.MigrationUtil;

/**
 * Test of the migration <code>Ticket_30978_currency_constraints</code> of the migration module
 * <code>tl-element</code>, which restricts the values of a currency.
 *
 * <p>
 * The test brings the stored model into the state before the migration and runs the processors of the
 * migration file.
 * </p>
 */
@SuppressWarnings("javadoc")
public class TestCurrencyConstraints extends AbstractLinkTableMigrationTest {

	private static final String MIGRATION_MODULE = "tl-element";

	private static final String MIGRATION_FILE =
		"Ticket_30978_currency_constraints" + MigrationUtil.MIGRATION_FILE_SUFFIX;

	private static final String OLD_MODEL =
		"<delete-property name='tl.units:Currency#name'/>"
			+ "<update-property name='tl.units:Currency#factor' mandatory='false'/>"
			+ "<update-annotations name='tl.units:Currency#factor'><annotations>"
			+ "<delete-protected/></annotations></update-annotations>"
			+ "<update-annotations name='tl.units:Currency#format'><annotations>"
			+ "<default-value><string value='0.00'/></default-value></annotations></update-annotations>";

	public void testRestrictsValues() throws Exception {
		String baseline = readBaseline();
		assertNotNull("No model baseline stored.", baseline);
		boolean migrated = false;
		try {
			migrateStoredSchema(processors(migration(OLD_MODEL)));
			assertEquals(List.of(), constraints("factor"));
			assertEquals(List.of(), constraints("format"));
			assertEquals("baseUnit", partNames().get(0));

			migrateStoredSchema(migrationProcessors());
			migrated = true;

			assertEquals("name", partNames().get(0));
			assertEquals("true", part("name").getAttribute("override"));
			assertEquals(List.of("unique"), constraints("name"));
			assertEquals("true", part("factor").getAttribute("mandatory"));
			assertEquals(List.of("greater-than"), constraints("factor"));
			assertEquals(List.of("number-pattern"), constraints("format"));
			assertEquals("Other annotations are kept.", 1,
				part("factor").getElementsByTagNameNS("*", "delete-protected").getLength());
			assertEquals("Other annotations are kept.", 1,
				part("format").getElementsByTagNameNS("*", "default-value").getLength());
		} finally {
			if (!migrated) {
				migrateStoredSchema(migrationProcessors());
			}
			storeBaseline(baseline);
		}
	}

	private static void migrateStoredSchema(MigrationProcessor processor) throws Exception {
		BufferingProtocol log = new BufferingProtocol();
		PooledConnection connection = pool().borrowWriteConnection();
		try {
			processor.doMigration(new MigrationContext(log, connection), log, connection);
			connection.commit();
		} finally {
			pool().releaseWriteConnection(connection);
		}
		assertFalse("Migration reported errors: " + log.getErrors(), log.hasErrors());
	}

	private static MigrationProcessor migrationProcessors() {
		BufferingProtocol log = new BufferingProtocol();
		MigrationConfig migration = MigrationUtil.readMigration(log, MIGRATION_MODULE, MIGRATION_FILE);
		assertNotNull("Migration '" + MIGRATION_FILE + "' not found.", migration);
		assertFalse("Reading the migration failed: " + log.getErrors(), log.hasErrors());
		return processors(migration);
	}

	private static Element currency() throws Exception {
		Document document = DOMUtil.parse(readBaseline());
		return MigrationUtils.getTLTypeOrFail(new BufferingProtocol(),
			MigrationUtils.getTLModuleOrFail(document, "tl.units"), "Currency");
	}

	private static Element part(String name) throws Exception {
		return MigrationUtils.getTLTypePartOrFail(new BufferingProtocol(), currency(), name);
	}

	private static List<String> partNames() throws Exception {
		Element attributes = (Element) currency().getElementsByTagNameNS("*", "attributes").item(0);
		return elements(attributes).stream().map(part -> part.getAttribute("name")).toList();
	}

	/** The tags of the constraints annotated to the attribute of the given name. */
	private static List<String> constraints(String name) throws Exception {
		Node constraints = part(name).getElementsByTagNameNS("*", "constraints").item(0);
		return constraints == null ? List.of()
			: elements((Element) constraints).stream().map(Element::getLocalName).toList();
	}

	private static List<Element> elements(Element parent) {
		List<Element> result = new ArrayList<>();
		for (Node child = parent.getFirstChild(); child != null; child = child.getNextSibling()) {
			if (child instanceof Element element) {
				result.add(element);
			}
		}
		return result;
	}

	public static Test suite() {
		return suite(TestCurrencyConstraints.class);
	}

}
