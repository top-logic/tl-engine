/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.bpe.view;

import java.util.List;
import java.util.function.Supplier;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.bpe.bpml.BPMLDefinitions;
import com.top_logic.bpe.bpml.model.Collaboration;
import com.top_logic.bpe.bpml.model.ManualTask;
import com.top_logic.bpe.bpml.model.Node;
import com.top_logic.bpe.bpml.model.Participant;
import com.top_logic.bpe.bpml.model.Process;
import com.top_logic.bpe.execution.model.TlBpeExecutionFactory;
import com.top_logic.bpe.view.StepViewFunctions;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewElement;
import com.top_logic.layout.view.element.FieldElement;
import com.top_logic.layout.view.element.FieldsElement;
import com.top_logic.layout.view.element.FormElement;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLModel;
import com.top_logic.model.TLModule;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.TLType;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.model.ModelService;

/**
 * Test of {@link StepViewFunctions}: the fields of a process type in the start dialog and in the
 * default step view.
 *
 * <p>
 * The process type {@link #PROCESS} specializes the application type {@link #BASE}, which
 * specializes <code>tl.bpe.execution:ProcessExecution</code>. Its fields are those of the process
 * data: the attribute {@link #OWN} of the process type and {@link #INHERITED} of the application
 * type, none of the attributes the engine maintains.
 * </p>
 */
@SuppressWarnings("javadoc")
public class TestStepViewFunctions extends BasicTestCase {

	private static final String MODULE = "test.bpe.view.stepfields";

	private static final String BASE = "Base";

	private static final String PROCESS = "Request";

	private static final String INHERITED = "category";

	private static final String OWN = "subject";

	private static final String TASK_NAME = "Create";

	private static TLClass _processType;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		if (_processType == null) {
			_processType = inTx(() -> {
				TLModel model = ModelService.getApplicationModel();
				TLType stringType = model.getModule("tl.core").getType("String");
				TLModule module = TLModelUtil.addModule(model, MODULE);

				TLClass base = TLModelUtil.addClass(module, BASE);
				base.getGeneralizations().add(TlBpeExecutionFactory.getProcessExecutionType());
				TLModelUtil.addProperty(base, INHERITED, stringType);

				TLClass result = TLModelUtil.addClass(module, PROCESS);
				result.getGeneralizations().add(base);
				TLModelUtil.addProperty(result, OWN, stringType);
				return result;
			});
		}
	}

	/**
	 * The fields of a process type are its own attributes and those of its application
	 * generalizations, none of <code>tl.bpe.execution:ProcessExecution</code>.
	 */
	public void testProcessFields() {
		ViewElement.Config view = StepViewFunctions.processFields(_processType);

		List<String> fields = fields(((FieldsElement.Config) view.getContent()).getChildren());
		assertEquals(List.of(INHERITED, OWN), fields);
		assertNoEngineAttributes(fields);
	}

	/**
	 * The default step view of a task shows a form with the fields of the process type of the
	 * task's participant.
	 */
	public void testDefaultStepView() {
		ManualTask task = inTx(() -> {
			Collaboration collaboration = BPMLDefinitions.createCollaboration("Step view fields");
			ManualTask result = findTask(collaboration, TASK_NAME);
			Participant participant = result.getProcess().getParticipant();
			assertNotNull(participant);
			participant.setModelType(_processType);
			return result;
		});

		ViewElement.Config view = StepViewFunctions.defaultStepView(task);

		FormElement.Config form = (FormElement.Config) view.getContent();
		List<String> fields = fields(form.getChildren());
		assertEquals(List.of(INHERITED, OWN), fields);
		assertNoEngineAttributes(fields);
	}

	private static void assertNoEngineAttributes(List<String> fields) {
		for (TLStructuredTypePart part : TlBpeExecutionFactory.getProcessExecutionType().getAllParts()) {
			assertFalse("No field for the engine attribute " + part.getName() + ".",
				fields.contains(part.getName()));
		}
	}

	private static List<String> fields(List<? extends UIElement.Config> children) {
		return children.stream()
			.map(FieldElement.Config.class::cast)
			.map(FieldElement.Config::getAttribute)
			.toList();
	}

	private static ManualTask findTask(Collaboration collaboration, String name) {
		for (Process process : collaboration.getProcesses()) {
			for (Node node : process.getNodes()) {
				if (node instanceof ManualTask task && name.equals(task.getName())) {
					return task;
				}
			}
		}
		fail("No task " + name + ".");
		return null;
	}

	private static <T> T inTx(Supplier<T> operation) {
		KnowledgeBase kb = PersistencyLayer.getKnowledgeBase();
		try (Transaction tx = kb.beginTransaction()) {
			T result = operation.get();
			tx.commit();
			return result;
		}
	}

	public static Test suite() {
		return KBSetup.getSingleKBTest(
			ServiceTestSetup.createSetup(
				new TestSuite(TestStepViewFunctions.class),
				TypeIndex.Module.INSTANCE,
				SearchBuilder.Module.INSTANCE));
	}

}
