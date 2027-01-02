/*
 * SPDX-FileCopyrightText: 2027 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.model.migration;

import junit.framework.Test;

import test.com.top_logic.knowledge.service.db2.migration.processor.AbstractStorageTransformTest;

/**
 * Test of the transformation that replaces the navigation steps of the computed attributes of
 * module <code>tl-element</code> in the stored model.
 */
@SuppressWarnings("javadoc")
public class TestComputedAttributesTransform extends AbstractStorageTransformTest {

	@Override
	protected String getTransform() {
		return "/WEB-INF/kbase/migration/tl-element/Ticket_31106_computed_attributes.transform.xslt";
	}

	public void testMethods() throws Exception {
		assertMethodReplaced("com.top_logic.dob.schema.config.DBColumnType#getDBType()",
			implementation("com.top_logic.element.model.storage.TLPrimitiveDBTypeStorage"));
		assertMethodReplaced("com.top_logic.dob.schema.config.DBColumnType#getDBSize()",
			implementation("com.top_logic.element.model.storage.TLPrimitiveDBSizeStorage"));
		assertMethodReplaced("com.top_logic.dob.schema.config.DBColumnType#getDBPrecision()",
			implementation("com.top_logic.element.model.storage.TLPrimitiveDBPrecisionStorage"));
		assertMethodReplaced("com.top_logic.dob.schema.config.DBColumnType#isBinary()",
			implementation("com.top_logic.element.model.storage.TLPrimitiveBinaryStorage"));
		assertMethodReplaced("com.top_logic.model.TLAssociation#getEnds()",
			implementation("com.top_logic.element.model.storage.TLAssociationEndsStorage"));
		assertMethodReplaced("com.top_logic.model.DerivedTLTypePart#isDerived()",
			implementation("com.top_logic.element.model.storage.DerivedTLTypePartDerivedStorage"));
		assertMethodReplaced("com.top_logic.model.TLStructuredTypePart#isOverride()",
			implementation("com.top_logic.element.model.storage.TLStructuredTypePartOverrideStorage"));
		assertMethodReplaced("com.top_logic.model.TLStructuredTypePart#getDefinition()",
			implementation("com.top_logic.element.model.storage.TLStructuredTypePartDefinitionStorage"));
		assertMethodReplaced("com.top_logic.model.TLAssociationEnd#getEndIndex()",
			implementation("com.top_logic.element.model.storage.TLAssociationEndIndexStorage"));
		assertMethodReplaced("com.top_logic.model.TLReference#isBackwards()",
			implementation("com.top_logic.element.model.storage.TLReferenceBackwardsStorage"));
		assertMethodReplaced("com.top_logic.model.TLReference#getOpposite()",
			implementation("com.top_logic.element.model.storage.TLReferenceOppositeStorage"));
		assertMethodReplaced("com.top_logic.model.TLReference#getOppositeEnd()",
			implementation("com.top_logic.element.model.storage.TLReferenceOppositeEndStorage"));
		assertMethodReplaced("com.top_logic.knowledge.wrap.list.FastListElement#isDefault()",
			implementation("com.top_logic.element.model.storage.TLClassifierDefaultStorage"));
		assertMethodReplaced("com.top_logic.knowledge.service.Revision#getCommitNumber()",
			implementation("com.top_logic.element.model.storage.RevisionNumberStorage"));
		assertMethodReplaced("com.top_logic.knowledge.service.Revision#resolveDate()",
			implementation("com.top_logic.element.model.storage.RevisionDateStorage"));
		assertMethodReplaced("com.top_logic.knowledge.service.Revision#resolveAuthor()",
			implementation("com.top_logic.element.model.storage.RevisionAuthorStorage"));
		assertMethodReplaced("com.top_logic.knowledge.service.Revision#getLog()",
			implementation("com.top_logic.element.model.storage.RevisionLogStorage"));
		assertMethodReplaced("com.top_logic.knowledge.wrap.Document#getData()",
			implementation("com.top_logic.element.model.storage.DocumentContentStorage"));
		assertMethodReplaced("com.top_logic.knowledge.wrap.WebFolder#getContent()",
			implementation("com.top_logic.element.model.storage.WebFolderContentStorage"));
		assertMethodReplaced("com.top_logic.knowledge.wrap.person.Person#computeLocale()",
			implementation("com.top_logic.element.model.storage.PersonLocaleStorage"));
		assertMethodReplaced("com.top_logic.element.changelog.model.ChangeSet#isRevert()",
			implementation("com.top_logic.element.model.storage.ChangeSetRevertStorage"));
		assertMethodReplaced("com.top_logic.element.changelog.model.ChangeSet#isRedo()",
			implementation("com.top_logic.element.model.storage.ChangeSetRedoStorage"));
		assertMethodReplaced("com.top_logic.element.version.TagWrapper#getRevisionDate()",
			implementation("com.top_logic.element.model.storage.TagDateStorage"));
		assertMethodReplaced("com.top_logic.element.accesstoken.AccessTokenImpl#getName()",
			implementation("com.top_logic.element.model.storage.AccessTokenNameStorage"));
		assertMethodReplaced("com.top_logic.element.accesstoken.AccessTokenImpl#getOwner()",
			implementation("com.top_logic.element.model.storage.AccessTokenOwnerStorage"));
		assertMethodReplaced("com.top_logic.element.accesstoken.AccessTokenImpl#getCreatedAt()",
			implementation("com.top_logic.element.model.storage.AccessTokenCreatedStorage"));
		assertMethodReplaced("com.top_logic.element.accesstoken.AccessTokenImpl#connectionKind()",
			implementation("com.top_logic.element.model.storage.AccessTokenKindStorage"));
		assertMethodReplaced("com.top_logic.element.accesstoken.AccessTokenImpl#getPermissions()",
			implementation("com.top_logic.element.model.storage.AccessTokenPermissionsStorage"));
		assertMethodReplaced("com.top_logic.tool.boundsec.wrap.Group#isDefaultGroup()",
			implementation("com.top_logic.element.model.storage.GroupDefaultStorage"));
	}

	public void testValueOfReferencedObject() throws Exception {
		for (String attribute : new String[] { "abstract", "aggregate", "bag", "composite", "deletionPolicy",
			"historyType", "mandatory", "multiple", "ordered", "type" }) {
			assertDelegates("end", attribute);
		}
		assertDelegates("module", "model");
		assertDelegates("owner", "model");
	}

	private void assertDelegates(String reference, String attribute) throws Exception {
		assertReplaced(
			"<chain><get-value attribute=\"" + reference + "\"/><get-value attribute=\"" + attribute + "\"/></chain>",
			reference + "/" + attribute,
			storage("<implementation class=\"com.top_logic.element.model.storage.DelegatingValueStorage\" attribute=\""
				+ attribute + "\" reference=\"" + reference + "\"/>"));
	}

	public void testOwner() throws Exception {
		String expected = implementation("com.top_logic.element.model.storage.TLClassifierTypeStorage");
		assertReplaced("<chain><get-value attribute=\"owner\"></get-value></chain>", "owner", expected);
		assertReplaced("<get-value attribute=\"owner\"/>", "owner", expected);
	}

	public void testNoSteps() throws Exception {
		String expected = implementation("com.top_logic.element.model.storage.TLModelModelStorage");
		assertReplaced("<chain/>", null, expected);
		assertReplaced("<chain></chain>", null, expected);
		assertReplaced("<chain><!-- The object itself. --></chain>", null, expected);
	}

	/**
	 * A sequence of steps that contains a replaced one is another computation.
	 */
	public void testForeignSequence() throws Exception {
		assertUnchanged("<chain><get-value attribute=\"myReference\"/><get-value attribute=\"owner\"/></chain>",
			"myReference/owner");
		assertUnchanged("<chain><structure-parent/><get-value attribute=\"owner\"/></chain>", null);
		assertUnchanged("<chain><config-reference name=\"parent\" spec=\"\"/>"
			+ "<method-call method=\"com.top_logic.model.TLReference#getOpposite()\"/></chain>",
			"parent()/com.top_logic.model.TLReference#getOpposite()");
		assertUnchanged("<navigate-backwards type=\"my.module:MyType\" attribute-name=\"owner\"/>",
			"-my.module:MyType#owner");
	}

	public void testForeignStorage() throws Exception {
		assertUnchanged(implementation("test.app.MyStorage"));
		assertUnchanged(storage("<query expr=\"x -&gt; $x.get(`my.module:MyType#owner`)\"/>"));
		assertUnchanged("");
	}


	public void testForeignComputation() throws Exception {
		assertUnchanged("<method-call method=\"test.app.MyType#getValue()\"/>", "test.app.MyType#getValue()");
		assertUnchanged("<get-value attribute=\"myAttribute\"/>", "myAttribute");
	}

	public static Test suite() {
		return suite(TestComputedAttributesTransform.class);
	}

}
