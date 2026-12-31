/*
 * SPDX-FileCopyrightText: 2018 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.tool.dataImport;

import junit.framework.Test;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.util.sched.TestingScheduler;
import test.com.top_logic.util.sched.model.TaskTestUtil;

import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.tool.dataImport.AbstractDataImporter;
import com.top_logic.tool.dataImport.AutomaticDataImportTask;
import com.top_logic.tool.dataImport.AutomaticDataImportTask.Config;
import com.top_logic.util.sched.task.Task;
import com.top_logic.util.sched.task.log.TaskLog;
import com.top_logic.util.sched.task.result.TaskResult;
import com.top_logic.util.sched.task.result.TaskResult.ResultType;

/**
 * Test for {@link AutomaticDataImportTask}.
 * 
 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
 */
@SuppressWarnings("javadoc")
public class TestAutomaticDataImportTask extends BasicTestCase {

	public static class TestingDataImporter extends AbstractDataImporter {

		@Override
		protected void doPrepareImport() {
			// empty
		}

		@Override
		protected void doParseImport() {
			// empty
		}

		@Override
		protected void doCommitImport() {
			// empty
		}

		@Override
		protected void doCleanUpImporter() {
			// empty
		}

	}

	/** Maximum time in milliseconds to wait for the end of the task. */
	private static final long TIMEOUT = 20_000;

	private TestingScheduler _scheduler;

	@Override
	protected void tearDown() throws Exception {
		if (_scheduler != null) {
			_scheduler.stopAndJoin(20000);
		}
		super.tearDown();
	}

	private Config<?> newTaskConfig(String taskName) {
		Config<?> config = TypedConfiguration.newConfigItem(AutomaticDataImportTask.Config.class);
		config.setName(taskName);
		TaskTestUtil.setSchedulingAlgorithm(config, TaskTestUtil.newAlwaysSchedule());
		return config;
	}

	@SuppressWarnings({ "unchecked", "rawtypes" })
	public void testLogSuccessful() throws ConfigurationException, InterruptedException {
		Config<?> taskConfig = newTaskConfig("testLogSuccessful");
		taskConfig.setImporter((PolymorphicConfiguration) TypedConfiguration
			.createConfigItemForImplementationClass(TestingDataImporter.class));
		Task task = TaskTestUtil.createInstance(taskConfig);
		_scheduler = TestingScheduler.newStartedScheduler("testLogSuccessful");
		_scheduler.addTask(task);
		TaskResult result = waitForResult(task);
		assertEquals(ResultType.SUCCESS, result.getResultType());
	}

	private static TaskResult waitForResult(Task task) throws InterruptedException {
		long timeout = System.currentTimeMillis() + TIMEOUT;
		while (true) {
			// Without a log, the task has not been attached to the scheduler yet.
			TaskLog log = task.getLog();
			// The task log is persistent; see the results the task thread has committed. The update must
			// follow the access to the log, otherwise a log created in between is not visible.
			HistoryUtils.updateSessionRevision();
			TaskResult result = log == null ? null : log.getLastResult();
			if (result != null) {
				return result;
			}
			assertTrue("Task did not finish in time.", System.currentTimeMillis() < timeout);
			Thread.sleep(10);
		}
	}

	/**
	 * a cumulative {@link Test} for all Tests in {@link TestAutomaticDataImportTask}.
	 */
	public static Test suite() {
		return TestingScheduler.wrapSchedulerDependenciesSetup(TestAutomaticDataImportTask.class);
	}

}

