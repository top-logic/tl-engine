/*
 * SPDX-FileCopyrightText: 2027 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.contact.model.migration;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import junit.framework.Test;

import org.w3c.dom.Document;
import org.w3c.dom.Element;

import test.com.top_logic.element.model.migration.AbstractLinkTableMigrationTest;

import com.top_logic.basic.BufferingProtocol;
import com.top_logic.basic.Log;
import com.top_logic.basic.config.ConfigurationSchemaConstants;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.sql.DBHelper;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.basic.xml.DOMUtil;
import com.top_logic.dob.meta.BasicTypes;
import com.top_logic.dob.meta.MOClass;
import com.top_logic.dob.meta.MOReference;
import com.top_logic.dob.meta.MOReference.ReferencePart;
import com.top_logic.element.model.migration.model.MigrationUtils;
import com.top_logic.knowledge.service.migration.MigrationConfig;
import com.top_logic.knowledge.service.migration.MigrationProcessor;
import com.top_logic.knowledge.service.migration.MigrationUtil;
import com.top_logic.layout.scripting.recorder.ref.ApplicationObjectUtil;
import com.top_logic.model.annotate.TLDefaultValue;
import com.top_logic.model.internal.PersistentModelPart;
import com.top_logic.model.internal.PersistentType;
import com.top_logic.model.internal.PersistentTypePart;
import com.top_logic.model.migration.Util;
import com.top_logic.model.migration.data.MigrationException;
import com.top_logic.model.migration.data.Type;
import com.top_logic.util.TLContext;

/**
 * Tests that the migration of the organizational units keeps the options and the default value an
 * application has defined at the attributes of its stored model.
 *
 * <p>
 * The model upgrade during the start applies the difference between the model baseline and the model
 * of the application to the stored attributes, whatever annotations they have. Therefore, the
 * migration must make the baseline equal to the model of the application.
 * </p>
 */
@SuppressWarnings("javadoc")
public class TestOwnOrgUnitSettings extends AbstractLinkTableMigrationTest {

	private static final String MODULE = "orgStructure";

	private static final String TYPE = "OrgUnit.base";

	private static final String BOSS = "boss";

	private static final String MEMBER = "member";

	private static final String ORG_ID = "orgID";

	private static final List<String> ATTRIBUTES = List.of(BOSS, MEMBER, ORG_ID);

	/** The restriction of the options at {@link #BOSS} and {@link #MEMBER} before the migration. */
	private static final String PERSONS_ONLY = "<constraint><config-reference name=\"PersonContact\"/></constraint>";

	private static final String OTHERS = "<sort-order value=\"20.0\"/><delete-protected/>";

	private static final String OWN_OPTIONS =
		"<options><options-by-expression function=\"x -&gt; all(`Contacts:PersonContact`).filter(p -&gt; $p != $x)\"/></options>";

	/** The tag of the annotation {@link TLDefaultValue}. */
	private static final String DEFAULT_VALUE = "default-value";

	private static final String OWN_DEFAULT =
		"<" + DEFAULT_VALUE + "><provider class=\"com.top_logic.element.structured.util.NumberHandlerDefaultProvider\""
			+ " pattern=\"MY%NUMBER%\" sequence-name=\"Mine\"/></" + DEFAULT_VALUE + ">";

	private static final String NUMBER_DEFAULT =
		"<" + DEFAULT_VALUE + "><provider class=\"com.top_logic.element.structured.util.NumberHandlerDefaultProvider\""
			+ " number-pattern=\"00000\" pattern=\"O%NUMBER%\" sequence-name=\"OrgUnit\"/></" + DEFAULT_VALUE + ">";

	/** Start of the value stored in the annotations column. */
	private static final String ROOT = "<config xmlns:config=\"" + ConfigurationSchemaConstants.CONFIG_NS
		+ "\" config:interface=\"" + PersistentModelPart.AnnotationConfigs.class.getName() + "\">";

	private final Map<String, String> _originalAnnotations = new HashMap<>();

	private String _originalBaseline;

	private final Map<String, Set<String>> _modelAnnotations = new HashMap<>();

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_originalBaseline = readBaseline();
		for (String attribute : ATTRIBUTES) {
			_originalAnnotations.put(attribute, stored(attribute));
			_modelAnnotations.put(attribute, baseline(attribute));
		}
		storeOldBaseline();
	}

	@Override
	protected void tearDown() throws Exception {
		for (String attribute : ATTRIBUTES) {
			store(attribute, _originalAnnotations.get(attribute));
		}
		storeBaseline(_originalBaseline);
		super.tearDown();
	}

	/** An attribute with the annotations of the old model gets those of the current model. */
	public void testUnchanged() throws Exception {
		store(BOSS, config(PERSONS_ONLY + OTHERS));
		store(MEMBER, config(PERSONS_ONLY + OTHERS));
		store(ORG_ID, config(OTHERS));

		migrate();

		assertStored(BOSS, OTHERS);
		assertStored(MEMBER, OTHERS);
		assertStored(ORG_ID, NUMBER_DEFAULT + OTHERS);
		assertNothingToUpgrade();
	}

	/** Options of the application are kept. */
	public void testOwnOptions() throws Exception {
		store(BOSS, config(OWN_OPTIONS + OTHERS));
		store(MEMBER, config(OWN_OPTIONS + OTHERS));

		migrate();

		assertStored(BOSS, OWN_OPTIONS + OTHERS);
		assertStored(MEMBER, OWN_OPTIONS + OTHERS);
		assertNothingToUpgrade();
	}

	/** A default value of the application is kept. */
	public void testOwnNumber() throws Exception {
		store(ORG_ID, config(OWN_DEFAULT + OTHERS));

		migrate();

		assertStored(ORG_ID, OWN_DEFAULT + OTHERS);
		assertNothingToUpgrade();
	}

	/** Options of the application that were added to the restriction are kept together with it. */
	public void testOwnOptionsWithRestriction() throws Exception {
		store(BOSS, config(OWN_OPTIONS + PERSONS_ONLY + OTHERS));
		store(MEMBER, config(OWN_OPTIONS + PERSONS_ONLY + OTHERS));

		migrate();

		for (String attribute : List.of(BOSS, MEMBER)) {
			String annotations = DOMUtil.parse(stored(attribute)).getDocumentElement().getTextContent();
			assertTrue(annotations, annotations.contains("filter(p -> $p != $x)"));
			assertTrue(annotations, annotations.contains("$option.instanceOf(`Contacts:PersonContact`)"));
		}
		assertNothingToUpgrade();
	}

	/** The upgrade changes only what differs between the baseline and the model of the application. */
	private void assertNothingToUpgrade() throws Exception {
		for (String attribute : ATTRIBUTES) {
			assertEquals("Baseline of '" + attribute + "'.", _modelAnnotations.get(attribute), baseline(attribute));
		}
	}

	private void assertStored(String attribute, String expected) throws Exception {
		assertEquals("Stored '" + attribute + "'.", annotations(config(expected)), annotations(stored(attribute)));
	}

	private void migrate() throws Exception {
		BufferingProtocol log = new BufferingProtocol();
		MigrationConfig migration =
			MigrationUtil.readMigration(log, "tl-contact", "Ticket_31107_options_at_attribute.migration.xml");
		log.checkErrors();

		InstantiationContext context = new DefaultInstantiationContext(log);
		List<MigrationProcessor> processors = new ArrayList<>();
		for (PolymorphicConfiguration<? extends MigrationProcessor> config : migration.getPreProcessors()) {
			processors.add(context.getInstance(config));
		}
		for (PolymorphicConfiguration<? extends MigrationProcessor> config : migration.getProcessors()) {
			processors.add(context.getInstance(config));
		}
		log.checkErrors();

		for (MigrationProcessor processor : processors) {
			migrate(processor, null);
		}
	}

	private void store(String attribute, String annotations) throws Exception {
		migrate(noProcessor(), (context, log, connection) -> {
			Util util = context.getSQLUtils();
			util.updateTypePartAnnotations(connection, owner(util, connection), attribute, annotations);
		});
	}

	private String stored(String attribute) throws Exception {
		String[] result = { null };
		migrate(noProcessor(), (context, log, connection) -> {
			MOClass table = table(ApplicationObjectUtil.META_ATTRIBUTE_OBJECT_TYPE);
			DBHelper sqlDialect = connection.getSQLDialect();
			try (PreparedStatement statement = connection.prepareStatement(
				"SELECT " + sqlDialect.columnRef(column(table, PersistentModelPart.ANNOTATIONS_MO_ATTRIBUTE))
					+ " FROM " + sqlDialect.tableRef(table.getDBMapping().getDBName())
					+ " WHERE " + sqlDialect.columnRef(((MOReference) table.getAttribute(PersistentTypePart.OWNER_ATTR))
						.getColumn(ReferencePart.name).getDBName()) + " = ?"
					+ " AND " + sqlDialect.columnRef(column(table, PersistentType.NAME_ATTR)) + " = ?"
					+ " AND " + sqlDialect.columnRef(BasicTypes.REV_MAX_DB_NAME) + " = ?")) {
				statement.setObject(1, owner(context.getSQLUtils(), connection).getID().toStorageValue());
				statement.setString(2, attribute);
				statement.setLong(3, MAX);
				try (ResultSet rows = statement.executeQuery()) {
					assertTrue("No attribute '" + attribute + "'.", rows.next());
					result[0] = rows.getString(1);
				}
			}
		});
		return result[0];
	}

	private static String column(MOClass table, String attribute) {
		return table.getAttributeOrNull(attribute).getDbMapping()[0].getDBName();
	}

	private static Type owner(Util util, PooledConnection connection) throws Exception {
		return util.getTLTypeOrFail(connection, TLContext.TRUNK_ID, MODULE, TYPE);
	}

	/** Stores the baseline with the annotations the attributes have before the migration. */
	private void storeOldBaseline() throws Exception {
		migrate(noProcessor(), (context, log, connection) -> MigrationUtils.modifyTLModel(log, connection, model -> {
			for (String attribute : List.of(BOSS, MEMBER)) {
				Element restriction = DOMUtil.parse(PERSONS_ONLY).getDocumentElement();
				baselineAnnotations(log, model, attribute).appendChild(model.importNode(restriction, true));
			}
			Element annotations = baselineAnnotations(log, model, ORG_ID);
			for (Element annotation : DOMUtil.elements(annotations)) {
				if (DEFAULT_VALUE.equals(annotation.getTagName())) {
					annotations.removeChild(annotation);
					return Boolean.TRUE;
				}
			}
			throw new AssertionError("No default value at '" + ORG_ID + "'.");
		}));
	}

	private static Set<String> baseline(String attribute) throws Exception {
		BufferingProtocol log = new BufferingProtocol();
		Element annotations = baselineAnnotations(log, DOMUtil.parse(readBaseline()), attribute);
		log.checkErrors();
		return annotations(ROOT + DOMUtil.toString(annotations, false, false) + "</config>");
	}

	private static Element baselineAnnotations(Log log, Document model, String attribute) {
		try {
			Element type = MigrationUtils.getTLTypeOrFail(log, MigrationUtils.getTLModuleOrFail(model, MODULE), TYPE);
			return MigrationUtils.getModelPartAnnotations(log, MigrationUtils.getTLTypePartOrFail(log, type, attribute));
		} catch (MigrationException ex) {
			throw new AssertionError(ex);
		}
	}

	/** The given annotations as they are stored at an attribute. */
	private static String config(String annotations) {
		return ROOT + "<annotations>" + annotations + "</annotations></config>";
	}

	private static Set<String> annotations(String stored) throws Exception {
		return Util.parsePersistentAnnotations(stored)
			.getAnnotations()
			.stream()
			.map(Object::toString)
			.collect(Collectors.toSet());
	}

	public static Test suite() {
		return suite(TestOwnOrgUnitSettings.class);
	}

}
