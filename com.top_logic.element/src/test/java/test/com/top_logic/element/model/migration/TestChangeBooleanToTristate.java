/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.element.model.migration;

import junit.framework.Test;

import org.w3c.dom.Document;
import org.w3c.dom.Element;

import com.top_logic.basic.BufferingProtocol;
import com.top_logic.basic.xml.DOMUtil;
import com.top_logic.element.meta.AttributeOperations;
import com.top_logic.element.meta.TypeSpec;
import com.top_logic.element.model.DynamicModelService;
import com.top_logic.element.model.migration.ChangeAttributeTargetType;
import com.top_logic.element.model.migration.model.MigrationUtils;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.I18NConstants;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Revision;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.WrapperHistoryUtils;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLModule;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.model.ModelService;

/**
 * Test of {@link ChangeAttributeTargetType} changing a boolean attribute to a tristate: the stored
 * values are kept, and an object without a stored value is read as empty.
 */
@SuppressWarnings("javadoc")
public class TestChangeBooleanToTristate extends AbstractLinkTableMigrationTest {

	private static final String MODULE = "TestChangeBooleanToTristate";

	private static final String TYPE = "Holder";

	private static final String FLAG = "flag";

	private static final String MIGRATION =
		"<change-part-type part='" + MODULE + ":" + TYPE + "#" + FLAG + "' target='" + TypeSpec.TRISTATE_TYPE + "'/>";

	private static final String BASELINE_MODULE =
		"<module name='" + MODULE + "'><types><class name='" + TYPE + "'><attributes><property name='" + FLAG
			+ "' type='" + TypeSpec.BOOLEAN_TYPE + "'/></attributes></class></types></module>";

	public void testKeepsValues() throws Exception {
		KnowledgeBase kb = PersistencyLayer.getKnowledgeBase();
		TLModule module;
		TLObject enabled;
		TLObject disabled;
		TLObject unset;
		try (Transaction tx = kb.beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			module = TLModelUtil.addModule(ModelService.getApplicationModel(), MODULE);
			TLClass type = TLModelUtil.addClass(module, TYPE);
			TLModelUtil.addProperty(type, FLAG, TLModelUtil.findType(TypeSpec.BOOLEAN_TYPE));
			tx.commit();
		}
		TLClass type = (TLClass) module.getType(TYPE);
		try (Transaction tx = kb.beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			enabled = create(type);
			enabled.tUpdateByName(FLAG, Boolean.TRUE);
			disabled = create(type);
			disabled.tUpdateByName(FLAG, Boolean.FALSE);
			unset = create(type);
			tx.commit();
		}
		Revision revision = HistoryUtils.getLastRevision();
		assertEquals(Boolean.FALSE, unset.tValueByName(FLAG));

		String baseline = readBaseline();
		assertNotNull("No model baseline stored.", baseline);
		try {
			storeBaseline(withModule(baseline));

			migrate(processors(migration(MIGRATION)), null);

			assertEquals("The stored model matches a model declaring the tristate.", TypeSpec.TRISTATE_TYPE,
				baselineType(readBaseline()));

			// The current objects are cached; the objects in their revision are read from the database.
			assertEquals(TypeSpec.TRISTATE_TYPE, TLModelUtil.qualifiedName(flag(revision, enabled).getType()));
			assertEquals(Boolean.TRUE, value(revision, enabled));
			assertEquals(Boolean.FALSE, value(revision, disabled));
			assertNull("An object without a stored value has no value.", value(revision, unset));
		} finally {
			storeBaseline(baseline);
			try (Transaction tx = kb.beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
				enabled.tDelete();
				disabled.tDelete();
				unset.tDelete();
				module.tDelete();
				tx.commit();
			}
		}
	}

	/**
	 * The given baseline with {@link #BASELINE_MODULE} as last element of its root.
	 */
	private static String withModule(String baseline) {
		int end = baseline.lastIndexOf("</");
		return baseline.substring(0, end) + BASELINE_MODULE + baseline.substring(end);
	}

	private static TLObject create(TLClass type) {
		return DynamicModelService.getFactoryFor(MODULE).createObject(type);
	}

	/**
	 * The value read with the storage of the part as it is in the database. The cache of the model
	 * still resolves the part before the migration.
	 */
	private static Object value(Revision revision, TLObject object) {
		TLStructuredTypePart flag = flag(revision, object);
		return AttributeOperations.getStorageImplementation(flag)
			.getAttributeValue(WrapperHistoryUtils.getWrapper(revision, object), flag);
	}

	private static TLStructuredTypePart flag(Revision revision, TLObject object) {
		return WrapperHistoryUtils.getWrapper(revision, object.tType()).getPart(FLAG);
	}

	private static String baselineType(String baseline) throws Exception {
		Document document = DOMUtil.parse(baseline);
		BufferingProtocol log = new BufferingProtocol();
		Element type =
			MigrationUtils.getTLTypeOrFail(log, MigrationUtils.getTLModuleOrFail(document, MODULE), TYPE);
		return MigrationUtils.getTLTypePartOrFail(log, type, FLAG).getAttribute("type");
	}

	public static Test suite() {
		return suite(TestChangeBooleanToTristate.class);
	}

}
