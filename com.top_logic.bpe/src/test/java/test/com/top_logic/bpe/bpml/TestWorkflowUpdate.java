/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.bpe.bpml;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.TimeUnit;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.bpe.bpml.BPMLDefinitions;
import com.top_logic.bpe.bpml.model.BoundaryEvent;
import com.top_logic.bpe.bpml.model.Collaboration;
import com.top_logic.bpe.bpml.model.DefaultGateway;
import com.top_logic.bpe.bpml.model.Lane;
import com.top_logic.bpe.bpml.model.MessageEventDefinition;
import com.top_logic.bpe.bpml.model.Node;
import com.top_logic.bpe.bpml.model.Participant;
import com.top_logic.bpe.bpml.model.Process;
import com.top_logic.bpe.bpml.model.ScriptTask;
import com.top_logic.bpe.bpml.model.TimerEventDefinition;
import com.top_logic.bpe.util.Updater;
import com.top_logic.model.TLObject;
import com.top_logic.model.search.expr.config.SearchBuilder;

/**
 * Test for {@link Updater} with all workflow definitions of this module.
 *
 * @see WorkflowUpdateCheck
 */
@SuppressWarnings("javadoc")
public class TestWorkflowUpdate extends BasicTestCase {

	public void testWorkflowsOfModule() throws IOException {
		assertTrue(WorkflowUpdateCheck.checkAll("src/main/java", "src/test/java", "src/test/fixture") > 40);
	}

	/** The values that are not visible in a diagram or decide the execution. */
	public void testAttributes() throws Exception {
		Collaboration workflow = importAll();
		checkAttributes(workflow);
		WorkflowUpdateCheck.check(workflow);
		checkAttributes(workflow);

		Collaboration copy = WorkflowUpdateCheck.inTransaction(
			() -> BPMLDefinitions.importCollaboration(BPMLDefinitions.export(workflow, true)));
		checkAttributes(copy);
	}

	private void checkAttributes(Collaboration workflow) {
		assertFalse(BoundaryEvent.class.cast(node(workflow, "Reminder")).getCancelActivity());
		assertTrue(BoundaryEvent.class.cast(node(workflow, "Timeout")).getCancelActivity());
		assertTrue(BoundaryEvent.class.cast(node(workflow, "Withdrawn")).getCancelActivity());
		assertFalse(BoundaryEvent.class.cast(node(workflow, "Changed")).getCancelActivity());
		assertEquals(Long.valueOf(TimeUnit.HOURS.toMillis(1)), delay(workflow, "Reminder"));
		assertEquals(Long.valueOf(TimeUnit.HOURS.toMillis(2)), delay(workflow, "Timeout"));
		assertEquals("Otherwise", ((DefaultGateway) node(workflow, "Decision")).getDefaultFlow().getExtId());
		assertTrue(node(workflow, "Notify") instanceof ScriptTask);
		assertEquals("Order\nsent", node(workflow, "OrderSent").getName());

		Lane team = node(workflow, "Decision").getLane();
		assertEquals("Team", team.getName());
		assertEquals("Office", node(workflow, "Check").getLane().getName());
		assertEquals("Storage", node(workflow, "Notify").getLane().getName());
		assertEquals(List.of("Office", "Storage"), team.getLanes().stream().map(Lane::getName).toList());

		for (Process process : workflow.getProcesses()) {
			assertEquals("CustomerProcess".equals(process.getExtId()), process.getIsExecutable());
		}
		for (Participant participant : workflow.getParticipants()) {
			assertEquals("Customer".equals(participant.getName()), participant.getDynamicName() != null);
		}
		assertNotNull(workflow.getMessageFlows().iterator().next().getConnectExpession());
	}

	/** A change in the diagram arrives, all other values are kept. */
	public void testChangedDiagram() throws Exception {
		Collaboration workflow = importAll();
		Node reminder = node(workflow, "Reminder");
		TLObject timer = ((BoundaryEvent) reminder).getDefinition();
		TLObject signal = ((BoundaryEvent) node(workflow, "Changed")).getDefinition();
		TLObject replaced = ((BoundaryEvent) node(workflow, "Withdrawn")).getDefinition();

		String diagram = WorkflowUpdateCheck.diagram(workflow);
		String changed = diagram
			.replace("name=\"Reminder\" cancelActivity=\"false\"", "name=\"Remember\" cancelActivity=\"false\"")
			.replace("name=\"Timeout\" cancelActivity=\"true\"", "name=\"Timeout\" cancelActivity=\"false\"")
			.replaceFirst("(id=\"Withdrawn\".*?)signalEventDefinition", "$1messageEventDefinition");
		WorkflowUpdateCheck.inTransaction(() -> {
			BPMLDefinitions.updateFromDiagram(workflow, changed);
			return null;
		});

		assertSame(reminder, node(workflow, "Reminder"));
		assertEquals("Remember", reminder.getName());
		assertFalse(((BoundaryEvent) reminder).getCancelActivity());
		assertSame(timer, ((BoundaryEvent) reminder).getDefinition());
		assertEquals(Long.valueOf(TimeUnit.HOURS.toMillis(1)), delay(workflow, "Reminder"));
		assertFalse(((BoundaryEvent) node(workflow, "Timeout")).getCancelActivity());
		assertEquals(Long.valueOf(TimeUnit.HOURS.toMillis(2)), delay(workflow, "Timeout"));
		assertSame(signal, ((BoundaryEvent) node(workflow, "Changed")).getDefinition());
		assertTrue(((BoundaryEvent) node(workflow, "Withdrawn")).getDefinition() instanceof MessageEventDefinition);
		assertFalse("A definition that is no longer used is deleted.", replaced.tValid());
		WorkflowUpdateCheck.check(workflow);
	}

	private static Collaboration importAll() {
		return WorkflowUpdateCheck.inTransaction(() -> BPMLDefinitions.importCollaboration(
			BinaryDataFactory.createBinaryData(TestWorkflowUpdate.class, "fixtures/all-attributes.bpmn.xml")));
	}

	private static Node node(Collaboration workflow, String id) {
		return workflow.getProcesses().stream().flatMap(process -> process.getNodes().stream())
			.filter(node -> id.equals(node.getExtId())).findFirst().get();
	}

	private static Long delay(Collaboration workflow, String id) {
		return ((TimerEventDefinition) ((BoundaryEvent) node(workflow, id)).getDefinition()).getDelayInMillis();
	}

	public static Test suite() {
		return KBSetup.getSingleKBTest(
			ServiceTestSetup.createSetup(
				new TestSuite(TestWorkflowUpdate.class),
				TypeIndex.Module.INSTANCE,
				SearchBuilder.Module.INSTANCE));
	}

}
