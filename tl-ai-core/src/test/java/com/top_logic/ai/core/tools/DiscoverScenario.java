/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.tools;

import java.util.Collection;
import java.util.List;
import java.util.Set;

import com.top_logic.ai.core.agent.ExecutionMode;
import com.top_logic.ai.core.agent.SecurityContext;
import com.top_logic.ai.core.agent.ToolContext;
import com.top_logic.ai.core.agent.TransactionScope;
import com.top_logic.ai.core.agent.approval.ApprovalCallback;
import com.top_logic.ai.core.security.ModelSecurity;
import com.top_logic.ai.tool.api.Tool;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.tool.boundsec.BoundCommandGroup;
import com.top_logic.util.model.ModelService;

/**
 * Objects of the test model <code>test.agentrep</code> for the tests of the Discover rule of the data
 * tools: a table whose parts are a readable, a discoverable and an undiscoverable part, and whose
 * lead is the undiscoverable one.
 *
 * <p>
 * The run of {@link #context()} reads the table and the readable part, discovers the other part and
 * reads its note through an attribute right, and may not discover the third part. It may write
 * nothing.
 * </p>
 */
public final class DiscoverScenario {

	/** The module of the test types. */
	public static final String MODULE = "test.agentrep";

	/** The type of the parts. */
	public static final String PART = "Part";

	/** The type of the table. */
	public static final String TABLE = "Table";

	/** The name attribute of the parts and of the table. */
	public static final String NAME = "name";

	/** The note attribute of a part, readable for the discoverable part through an attribute right. */
	public static final String NOTE = "note";

	/** The multiple reference of the table to its parts. */
	public static final String PARTS = "parts";

	/** The single reference of the table to its lead. */
	public static final String LEAD = "lead";

	/** The name of the undiscoverable part, which no answer may contain. */
	public static final String SECRET = "secret part";

	/** The note of the discoverable part. */
	public static final String VISIBLE_NOTE = "visible note";

	/** The part the run may read. */
	public final TLObject _readable = newObject(PART, NAME, "readable part");

	/** The part the run may discover but not read. */
	public final TLObject _discovered = newObject(PART, NAME, "discovered part", NOTE, VISIBLE_NOTE);

	/** The part the run may not discover. */
	public final TLObject _hidden = newObject(PART, NAME, SECRET);

	/** The table referencing the three parts, and the undiscoverable one as its lead. */
	public final TLObject _table = newObject(TABLE, NAME, "table", PARTS, List.of(_readable, _discovered, _hidden),
		LEAD, _hidden);

	/** The rights of the run: see the class comment. */
	public ModelSecurity rights() {
		return new Rights(Set.of(_table, _readable), Set.of(_discovered), Set.of(NOTE));
	}

	/** A tool context of a run with the {@link #rights()} of this scenario. */
	public ToolContext context() {
		return context(rights());
	}

	/** The qualified name of the given attribute of the given test type, in TL-Script quotes. */
	public static String attribute(String type, String attribute) {
		return "`" + MODULE + ":" + type + "#" + attribute + "`";
	}

	/** A tool context of a run with the given rights. */
	public static ToolContext context(ModelSecurity security) {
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

	/** A new object of the given test type with the given values, committed. */
	public static TLObject newObject(String typeName, Object... namesAndValues) {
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
}
