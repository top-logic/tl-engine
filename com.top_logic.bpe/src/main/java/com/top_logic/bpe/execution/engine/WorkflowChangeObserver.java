/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.bpe.execution.engine;

import java.util.Map;

import com.top_logic.dob.MetaObject;
import com.top_logic.dob.identifier.ObjectKey;
import com.top_logic.knowledge.event.ChangeSet;
import com.top_logic.knowledge.event.ItemChange;
import com.top_logic.knowledge.event.ItemUpdate;
import com.top_logic.knowledge.objects.KnowledgeItemUtil;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.UpdateEvent;
import com.top_logic.knowledge.service.UpdateListener;

/**
 * {@link UpdateListener} requesting the role rules of the {@link StepRoleRuleContributor} to be
 * loaded again after a local commit created, changed or deleted an element of a workflow.
 *
 * <p>
 * An element of a workflow is an object stored in a table of the workflow definitions (a subtype
 * of {@link #WORKFLOW_TABLE}). A reference with several values of such an element is stored in an
 * association table; a change of it is a change of the element, too. Process executions and their
 * tokens are not elements of a workflow.
 * </p>
 *
 * <p>
 * Commits of other cluster nodes are left out: the node committing the change requests the reload,
 * which reaches all nodes.
 * </p>
 */
public class WorkflowChangeObserver implements UpdateListener {

	/**
	 * Name of the table all tables of workflow definitions are derived from.
	 */
	public static final String WORKFLOW_TABLE = "BPItem";

	@Override
	public void notifyUpdate(KnowledgeBase sender, UpdateEvent event) {
		if (event.isRemote()) {
			return;
		}
		if (touchesWorkflow(sender, event.getChanges())) {
			StepRoleRuleContributor.refresh();
		}
	}

	private static boolean touchesWorkflow(KnowledgeBase kb, ChangeSet changes) {
		return touchesWorkflow(kb, changes.getCreations())
			|| touchesWorkflow(kb, changes.getUpdates())
			|| touchesWorkflow(kb, changes.getDeletions());
	}

	private static boolean touchesWorkflow(KnowledgeBase kb, Iterable<? extends ItemChange> changes) {
		for (ItemChange change : changes) {
			MetaObject table = change.getObjectType();
			if (isWorkflowTable(table)) {
				return true;
			}
			if (!KnowledgeItemUtil.isPureObjectType(kb, table)) {
				// A link: it belongs to the element it starts or ends at.
				if (referencesWorkflow(change.getValues())) {
					return true;
				}
				if (change instanceof ItemUpdate update && update.getOldValues() != null
					&& referencesWorkflow(update.getOldValues())) {
					return true;
				}
			}
		}
		return false;
	}

	private static boolean referencesWorkflow(Map<String, Object> values) {
		for (Object value : values.values()) {
			if (value instanceof ObjectKey key && isWorkflowTable(key.getObjectType())) {
				return true;
			}
		}
		return false;
	}

	private static boolean isWorkflowTable(MetaObject table) {
		return table.isSubtypeOf(WORKFLOW_TABLE);
	}

}
