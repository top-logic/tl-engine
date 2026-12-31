/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.sched.task.duedate;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Date;
import java.util.List;

import com.top_logic.knowledge.objects.KnowledgeObject;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.tool.boundsec.wrap.AbstractBoundWrapper;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.impl.TLModelImpl;
import com.top_logic.model.util.TLModelUtil;

/**
 * Object with a date for tests.
 */
public class DueTestObject extends AbstractBoundWrapper {

	/** Table for {@link DueTestObject}s. */
	public static final String TABLE = "DueTest";

	/** Table for {@link DueTestObject}s without history. */
	public static final String UNVERSIONED_TABLE = "DueTestUnversioned";

	/** Column with the name of the object. */
	public static final String NAME = "name";

	/** Column with the {@link #getDue() date}. */
	public static final String DUE = "due";

	/** Column for changes by the action. */
	public static final String NOTE = "note";

	/** Date that cannot be calculated. */
	public static final String BROKEN = "broken";

	/** The type of all {@link DueTestObject}s. */
	public static final TLClass TYPE = createType();

	private static TLClass createType() {
		TLModelImpl model = new TLModelImpl();
		model.addCoreModule();
		return TLModelUtil.addClass(TLModelUtil.addModule(model, "test.duedate"), "Due");
	}

	/** Creates a {@link DueTestObject}. */
	public DueTestObject(KnowledgeObject ko) {
		super(ko);
	}

	/** Creates a {@link DueTestObject} in the current transaction. */
	public static DueTestObject create(KnowledgeBase kb, String table, String name, Object due) {
		DueTestObject result = (DueTestObject) kb.createKnowledgeObject(table).getWrapper();
		result.tSetData(NAME, name);
		result.setDue(due);
		return result;
	}

	/** All objects of the given table. */
	public static Collection<DueTestObject> all(KnowledgeBase kb, String table) {
		List<DueTestObject> result = new ArrayList<>();
		for (KnowledgeObject item : kb.getAllKnowledgeObjects(table)) {
			result.add((DueTestObject) item.getWrapper());
		}
		return result;
	}

	@Override
	public TLStructuredType tType() {
		return TYPE;
	}

	/** The name given by the test. */
	public String name() {
		return tGetDataString(NAME);
	}

	/** The date. */
	public Date getDue() {
		String due = tGetDataString(DUE);
		if (BROKEN.equals(due)) {
			throw new IllegalStateException("Broken date, expected in test.");
		}
		return due == null ? null : new Date(Long.parseLong(due));
	}

	/** Sets a time, {@link #BROKEN}, or <code>null</code>. */
	public void setDue(Object due) {
		tSetData(DUE, due == null ? null : due.toString());
	}

	/** The change made by the action. */
	public String getNote() {
		return tGetDataString(NOTE);
	}

	/** @see #getNote() */
	public void setNote(String note) {
		tSetData(NOTE, note);
	}

}
