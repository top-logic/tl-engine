/*
 * SPDX-FileCopyrightText: 2019 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.bpe.execution.engine;

import com.top_logic.basic.Logger;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.util.sched.task.impl.TaskImpl;

/**
 * Task processing the timer events of the running processes.
 * 
 * @author     <a href="mailto:fma@top-logic.com">fma</a>
 */
public class BPETimeoutTask extends TaskImpl {

	public BPETimeoutTask(InstantiationContext context, Config config) {
		super(context, config);
	}

	@Override
	public void run() {
		runWithResultProtocol(this::processTimeouts);

		super.run();
	}

	private void processTimeouts() {
		if (!ExecutionEngine.Module.INSTANCE.isActive()) {
			Logger.info("Process execution engine not active, skipping timeout processing.", BPETimeoutTask.class);
			return;
		}
		ExecutionEngine engine = ExecutionEngine.getInstance();

		KnowledgeBase theKB = PersistencyLayer.getKnowledgeBase();
		try (Transaction t = theKB.beginTransaction(I18NConstants.PROCESSED_TIMER_WORKFLOW_TASKS)) {
			engine.updateAll();
			t.commit();
		}
	}

	@Override
	public boolean isNodeLocal() {
		/* All nodes would run at the same time and process the same processes. The commit of all but
		 * one of them fails with a conflict, but by then, each node has already sent the mails of the
		 * process steps. */
		return false;
	}

}
