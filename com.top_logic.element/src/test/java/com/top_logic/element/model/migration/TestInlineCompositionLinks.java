/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.model.migration;

import static com.top_logic.knowledge.service.KBUtils.*;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import junit.framework.Test;

import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.dob.attr.MOPrimitive;
import com.top_logic.dob.meta.MOReference.DeletionPolicy;
import com.top_logic.dob.schema.config.AttributeConfig;
import com.top_logic.dob.schema.config.PrimitiveAttributeConfig;
import com.top_logic.element.model.schema.AbstractColumnAdaptionTest;
import com.top_logic.knowledge.KIReferenceConfig;
import com.top_logic.knowledge.service.Revision;
import com.top_logic.model.TLObject;

/**
 * Test of moving the links of a composition to declared columns with {@link InlineCompositionLinks}.
 */
@SuppressWarnings("javadoc")
public class TestInlineCompositionLinks extends AbstractColumnAdaptionTest {

	private static final String OWNER_COLUMN = "owner";

	private static final String REFERENCE_COLUMN = "ownerReference";

	private static final String ORDER_COLUMN = "position";

	/** The columns created by all tests of this class, since they stay in the database. */
	private static final Map<String, List<AttributeConfig>> CREATED_COLUMNS = new HashMap<>();

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_declaredColumns.putAll(CREATED_COLUMNS);
	}

	public void testMove() throws Exception {
		start(model(owner(""), part()));
		ObjectId first = create("first", "Owner", Map.of("name", "first"), "parts");
		ObjectId second = create("second", "Owner", Map.of("name", "second"), "parts");
		ObjectId a = create("a", "Part", Map.of("name", "a"), "name", CONTAINER);
		ObjectId b = create("b", "Part", Map.of("name", "b"), "name", CONTAINER);
		ObjectId c = create("c", "Part", Map.of("name", "c"), "name", CONTAINER);
		setParts(first, a, b);
		set(second, "name", "unrelated");
		setParts(first, b, a);
		setParts(first, a);
		inTransaction(() -> {
			object(first).tUpdateByName("parts", List.of());
			object(second).tUpdateByName("parts", List.of(object(c), object(a)));
		});
		set(a, "name", "changed");
		setParts(second, a);
		inTransaction(() -> object(second).tDelete());
		long rev = lastRevision();
		Map<String, Object> before = state(rev);

		declareColumns();
		start(model(owner(inlineStorage()), part()), processors());
		assertState(before, state(rev));
		assertEquals(List.of(List.of(0L)), sql("SELECT COUNT(*) FROM " + ref("HAS_STRUCTURE_CHILD") + " WHERE "
			+ ref("DEST_TYPE") + "='" + table() + "'"));
		assertTables();
	}

	/**
	 * The links of an overridden reference are stored with the definition that is shared with other
	 * structures. The tables of their parts have no column for the container.
	 */
	public void testOtherStructureWithSameDefinition() throws Exception {
		start(structures(""));
		ObjectId owner = create("owner", "Owner", Map.of("name", "owner"), "parts");
		ObjectId part = create("part", "Part", Map.of("name", "part"), "name", CONTAINER);
		ObjectId folder = create("folder", "Folder", Map.of("name", "folder"), "parts");
		ObjectId document = create("document", "Document", Map.of("name", "document"), "name", CONTAINER);
		setParts(owner, part);
		setParts(folder, document);
		long rev = lastRevision();
		Map<String, Object> before = state(rev);
		assertEquals(2, structureLinks());

		declareColumns();
		start(structures(inlineStorage()), processors());
		assertState(before, state(rev));
		assertEquals("Only the link of the other structure is left.", 1, structureLinks());
		assertTables();
	}

	private int structureLinks() throws Exception {
		return ((Number) sql("SELECT COUNT(*) FROM " + ref("HAS_STRUCTURE_CHILD") + " WHERE " + ref("DEST_TYPE")
			+ " IN ('" + table() + "', '" + otherTable() + "')").get(0).get(0)).intValue();
	}

	private String structures(String ownerAnnotations) {
		String container = "<generalizations><generalization type=\"Container\"/></generalizations>";
		String content = "<generalizations><generalization type=\"Content\"/></generalizations>";
		String override = "override=\"true\"";
		return model(
			"<interface name=\"Content\"/>",
			"<interface name=\"Container\"><attributes>"
				+ reference("parts", "Content", "composite=\"true\" multiple=\"true\" ordered=\"true\" abstract=\"true\"")
				+ "</attributes></interface>",
			type("Owner", otherTable(), "", container, property("name", "String"),
				reference("parts", "Part", override, ownerAnnotations)),
			type("Part", table(), "", content, property("name", "String")),
			type("Folder", otherTable(), "", container, property("name", "String"),
				reference("parts", "Document", override)),
			type("Document", otherTable(), "", content, property("name", "String")));
	}

	private static String inlineStorage() {
		return "<storage-algorithm><inline-list-storage container-column=\"" + OWNER_COLUMN
			+ "\" reference-column=\"" + REFERENCE_COLUMN + "\" order-column=\"" + ORDER_COLUMN
			+ "\"/></storage-algorithm>";
	}

	private static TLObject object(ObjectId id) {
		return object(id, Revision.CURRENT_REV);
	}

	private static void setParts(ObjectId owner, ObjectId... parts) {
		inTransaction(() -> object(owner).tUpdateByName("parts",
			List.of(parts).stream().map(TestInlineCompositionLinks::object).toList()));
	}

	private String owner(String annotations) {
		return type("Owner", otherTable(), "", "", property("name", "String"),
			reference("parts", "Part", "composite=\"true\" multiple=\"true\" ordered=\"true\"", annotations));
	}

	private String part() {
		return type("Part", table(), "", "", property("name", "String"));
	}

	private void declareColumns() {
		CREATED_COLUMNS.put(table(), List.of(
			reference(OWNER_COLUMN, "Object", false),
			reference(REFERENCE_COLUMN, "MetaAttribute", true),
			order()));
		_declaredColumns.putAll(CREATED_COLUMNS);
	}

	private static KIReferenceConfig reference(String name, String type, boolean monomorphic) {
		KIReferenceConfig result = TypedConfiguration.newConfigItem(KIReferenceConfig.class);
		result.setAttributeName(name);
		result.setValueType(type);
		result.setMonomorphic(monomorphic);
		result.setDeletionPolicy(DeletionPolicy.DELETE_REFERER);
		return result;
	}

	private static PrimitiveAttributeConfig order() {
		PrimitiveAttributeConfig result = TypedConfiguration.newConfigItem(PrimitiveAttributeConfig.class);
		result.setAttributeName(ORDER_COLUMN);
		result.setValueType(MOPrimitive.INTEGER);
		return result;
	}

	private String processors() {
		String table = " table=\"" + table() + "\"";
		return addReference(table, OWNER_COLUMN, "Object", false)
			+ addReference(table, REFERENCE_COLUMN, "MetaAttribute", true)
			+ "<add-mo-attribute" + table + "><mo_attribute att_name=\"" + ORDER_COLUMN
			+ "\" att_type=\"Integer\" mandatory=\"false\"/></add-mo-attribute>"
			+ "<inline-composition-links reference=\"" + type("Owner") + "#parts\" container=\"" + OWNER_COLUMN
			+ "\" container-reference=\"" + REFERENCE_COLUMN + "\" container-order=\"" + ORDER_COLUMN + "\"/>";
	}

	private static String addReference(String table, String name, String type, boolean monomorphic) {
		return "<add-mo-reference" + table + "><reference att_name=\"" + name + "\" target-type=\"" + type
			+ "\" monomorphic=\"" + monomorphic + "\" deletion-policy=\"delete-referer\"/></add-mo-reference>";
	}

	public static Test suite() {
		return suite(TestInlineCompositionLinks.class);
	}

}
