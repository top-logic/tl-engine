/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.search.view;

import java.util.ArrayList;
import java.util.List;

import junit.framework.Assert;

import com.top_logic.basic.AbortExecutionException;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.view.job.JobMonitor;
import com.top_logic.layout.view.job.JobPhase;

/**
 * A {@link JobMonitor} recording the messages and the progress of a job, cancelled on request.
 */
class RecordingMonitor implements JobMonitor {

	final List<ResKey> _messages = new ArrayList<>();

	final List<String> _progress = new ArrayList<>();

	boolean _cancelled;

	@Override
	public void setPhases(List<JobPhase> phases) {
		checkCancelled();
	}

	@Override
	public void beginPhase(String name) {
		checkCancelled();
	}

	@Override
	public void progress(double done, double total) {
		checkCancelled();
		Assert.assertTrue("Progress stays in its bounds.", done >= 0 && done <= total);
		_progress.add((long) done + "/" + (long) total);
	}

	@Override
	public void fraction(double fraction) {
		checkCancelled();
	}

	@Override
	public void indeterminate() {
		checkCancelled();
		_progress.add("?");
	}

	@Override
	public void message(ResKey message) {
		checkCancelled();
		_messages.add(message);
	}

	@Override
	public void checkCancelled() {
		if (_cancelled) {
			throw new AbortExecutionException();
		}
	}

	@Override
	public void uncancelable() {
		checkCancelled();
	}
}
