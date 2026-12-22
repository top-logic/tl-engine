/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.security;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import junit.framework.Test;

import com.top_logic.basic.config.ConfigurationDescriptor;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.command.CommandCliqueService;
import com.top_logic.layout.view.command.CreateTransientAction;
import com.top_logic.layout.view.command.DeleteObjectAction;
import com.top_logic.layout.view.command.GenericViewCommand;
import com.top_logic.layout.view.command.PersistTransientAction;
import com.top_logic.layout.view.command.ViewCommand;
import com.top_logic.layout.view.command.ViewCommandModel;
import com.top_logic.layout.view.form.TLObjectOverlay;
import com.top_logic.layout.view.security.CreateAccess;
import com.top_logic.layout.view.security.I18NConstants;
import com.top_logic.layout.view.security.OperationAccess;
import com.top_logic.layout.view.security.WithCommandId;
import com.top_logic.model.TLObject;
import com.top_logic.model.impl.TransientObjectFactory;
import com.top_logic.tool.execution.ExecutableState;
import com.top_logic.tool.execution.service.CommandApprovalService;
import com.top_logic.util.Resources;

/**
 * Tests that the {@link CommandApprovalService} decides about the operations and creations a command
 * declares ({@link OperationAccess}, {@link CreateAccess}) and those its actions bring
 * ({@link DeleteObjectAction}, {@link CreateTransientAction}, {@link PersistTransientAction}), and that
 * a {@link WithCommandId#getCommandId() command ID} exempts them from the rules excluding it.
 */
public class TestCommandApproval extends AbstractModelAccessTest {

	/** The channel holding the object or container of the command. */
	private static final String CHANNEL = "object";

	/** The channel holding the draft of a {@link PersistTransientAction}. */
	private static final String DRAFT_CHANNEL = "draft";

	private static final String GENERIC_COMMAND = "generic-command";

	/** A command ID no approval rule excludes. */
	private static final String OTHER_COMMAND = "otherCommand";

	private static final String FROZEN_REASON = "The project is frozen.";

	private static final String REVIEW_REASON = "The project is under review.";

	private static final String AUDIT_REASON = "The project is audited.";

	private static final String COMPLETED_REASON = "The project is completed.";

	private ViewChannel _object;

	private ViewChannel _draft;

	private ViewContext _context;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_context = new DefaultViewContext(
			new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test")));
		_object = new DefaultViewChannel(CHANNEL);
		_context.registerChannel(CHANNEL, _object);
		_draft = new DefaultViewChannel(DRAFT_CHANNEL);
		_context.registerChannel(DRAFT_CHANNEL, _draft);
	}

	@Override
	protected void tearDown() throws Exception {
		_context = null;
		_draft = null;
		_object = null;
		super.tearDown();
	}

	/**
	 * A rule excluding a command by its ID applies to an operation without ID and to one with another
	 * ID, but not to one with the excluded ID.
	 */
	public void testOperationExcluded() throws ConfigurationException {
		TLObject reviewed = newOwnProject(REVIEWED);

		becomeUser(_responsible);
		assertRefused(REVIEW_REASON, state(operation(null), reviewed));
		assertRefused(REVIEW_REASON, state(operation(OTHER_COMMAND), reviewed));
		assertAllowed(state(operation(END_REVIEW), reviewed));
		assertAllowed(state(operation(null), _project));
	}

	/**
	 * The ID exempts from the rules excluding it only: a second rule still refuses the operation,
	 * giving its reason.
	 */
	public void testOperationRefusedByOtherRule() throws ConfigurationException {
		TLObject audited = newOwnProject(AUDITED);
		TLObject frozen = newOwnProject(FROZEN);

		becomeUser(_responsible);
		assertRefused(REVIEW_REASON, state(operation(null), audited));
		assertRefused(AUDIT_REASON, state(operation(END_REVIEW), audited));
		assertRefused(FROZEN_REASON, state(operation(END_REVIEW), frozen));
	}

	/**
	 * The ID does not replace the access right.
	 */
	public void testOperationNeedsRight() throws ConfigurationException {
		TLObject reviewed = newOwnProject(REVIEWED);

		becomeUser(_outsider);
		assertDenied(I18NConstants.ERROR_WRITE_DENIED.getKey(), state(operation(END_REVIEW), reviewed));

		becomeUser(_roleless);
		assertHidden(state(operation(END_REVIEW), reviewed));
	}

	/**
	 * Every object of a collection needs the approval.
	 */
	public void testOperationOnCollection() throws ConfigurationException {
		List<TLObject> objects = List.of(_project, newOwnProject(REVIEWED));

		becomeUser(_responsible);
		assertRefused(REVIEW_REASON, state(operation(null), objects));
		assertAllowed(state(operation(END_REVIEW), objects));
	}

	/**
	 * Creating in a container needs the approval of the creation, with and without a reference. The
	 * reason of the rule is shown.
	 */
	public void testCreateRefusedByCreateRule() throws ConfigurationException {
		TLObject completed = newOwnProject(COMPLETED);

		becomeUser(_responsible);
		for (String reference : new String[] { null, TASKS }) {
			assertRefused(COMPLETED_REASON, state(create(reference, null), completed));
			assertRefused(COMPLETED_REASON, state(create(reference, OTHER_COMMAND), completed));
			assertAllowed(state(create(reference, END_REVIEW), completed));
			assertAllowed(state(create(reference, null), _project));
		}
	}

	/**
	 * Adding the created object to a reference writes the container, creating it in the context of the
	 * container only does not.
	 */
	public void testCreateRefusedByWriteRule() throws ConfigurationException {
		TLObject reviewed = newOwnProject(REVIEWED);
		TLObject audited = newOwnProject(AUDITED);

		becomeUser(_responsible);
		assertRefused(REVIEW_REASON, state(create(TASKS, null), reviewed));
		assertAllowed(state(create(TASKS, END_REVIEW), reviewed));
		assertRefused(AUDIT_REASON, state(create(TASKS, END_REVIEW), audited));

		assertAllowed(state(create(null, null), reviewed));
		assertAllowed(state(create(null, null), audited));
	}

	/**
	 * An abstract type, standing for the choice among its specializations, gives the reason of the
	 * rule as well.
	 */
	public void testCreateAbstractType() throws ConfigurationException {
		TLObject completed = newOwnProject(COMPLETED);
		String access = "<access><create in='$object' reference='" + qualified(PROJECT) + "#deliverables'/></access>";

		becomeUser(_responsible);
		assertAllowed(state(access, _project));
		assertRefused(COMPLETED_REASON, state(access, completed));
	}

	/**
	 * A rule refusing the creation without a reason to show hides the command.
	 */
	public void testCreateHidden() throws ConfigurationException {
		TLObject archived = newOwnProject(ARCHIVED);
		TLObject completed = newOwnProject(COMPLETED);

		becomeUser(_responsible);
		assertHidden(state(create(TASKS, null), archived));
		assertHidden(state(create(null, null), archived));
		assertHidden(state(create(TASKS, null), List.of(completed, archived)));
	}

	/**
	 * The ID does not replace the right to create.
	 */
	public void testCreateNeedsRight() throws ConfigurationException {
		TLObject completed = newOwnProject(COMPLETED);

		becomeUser(_outsider);
		assertDenied(I18NConstants.ERROR_CREATE_TYPE_DENIED__TYPE.getKey(), state(create(TASKS, END_REVIEW), completed));
	}

	/**
	 * In a collection of containers, the creation must be approved in every one.
	 */
	public void testCreateInCollection() throws ConfigurationException {
		TLObject completed = newOwnProject(COMPLETED);
		TLObject reviewed = newOwnProject(REVIEWED);

		becomeUser(_responsible);
		assertRefused(COMPLETED_REASON, state(create(TASKS, null), List.of(_project, completed, reviewed)));
		assertRefused(REVIEW_REASON, state(create(TASKS, null), List.of(reviewed, completed)));
		assertAllowed(state(create(TASKS, END_REVIEW), List.of(_project, completed, reviewed)));
	}

	/**
	 * The edited object decides for a form object editing it.
	 */
	public void testCreateInEditedObject() throws ConfigurationException {
		TLObject completed = newOwnProject(COMPLETED);

		becomeUser(_responsible);
		assertRefused(COMPLETED_REASON, state(create(TASKS, null), new TLObjectOverlay(completed)));
		assertAllowed(state(create(TASKS, null), new TLObjectOverlay(_project)));
	}

	/**
	 * A container not saved yet and a creation without a container are not checked.
	 */
	public void testCreateUnchecked() throws ConfigurationException {
		becomeUser(_root);
		assertAllowed(state(create(TASKS, null), draft(PROJECT, COMPLETED)));
		assertAllowed(state(create(TASKS, null), draft(PROJECT, REVIEWED)));
		assertAllowed(state("<access><create type='" + qualified(PROJECT) + "'/></access>", null));
	}

	/**
	 * The deletion an action brings is approved with the ID of the action.
	 */
	public void testDeleteObject() throws ConfigurationException {
		TLObject reviewed = newOwnProject(REVIEWED);
		TLObject frozen = newOwnProject(FROZEN);

		becomeUser(_responsible);
		assertRefused(REVIEW_REASON, state(deleteAction(null), reviewed));
		assertRefused(REVIEW_REASON, state(deleteAction(OTHER_COMMAND), reviewed));
		assertAllowed(state(deleteAction(END_REVIEW), reviewed));
		assertHidden(state(deleteAction(END_REVIEW), frozen));

		// The access of the command and the check of the action are decided independently.
		String access = "<access><operation name='Delete' object='$object' type='" + qualified(PROJECT) + "'"
			+ commandId(END_REVIEW) + "/></access>";
		assertRefused(REVIEW_REASON, state(access + deleteAction(null), reviewed));
		assertAllowed(state(access + deleteAction(END_REVIEW), reviewed));

		becomeUser(_outsider);
		assertDenied(I18NConstants.ERROR_DELETE_DENIED.getKey(), state(deleteAction(END_REVIEW), reviewed));
	}

	/**
	 * Creating a draft for a container is approved with the ID of the action.
	 */
	public void testCreateTransient() throws ConfigurationException {
		checkCreationAction(CreateTransientAction.Config.TAG_NAME);
	}

	/**
	 * Creating a persistent object in a container is approved with the ID of the action.
	 */
	public void testPersistTransient() throws ConfigurationException {
		_draft.set(draft(TASK, "created"));
		checkCreationAction(PersistTransientAction.Config.TAG_NAME);
	}

	private void checkCreationAction(String tag) throws ConfigurationException {
		TLObject completed = newOwnProject(COMPLETED);
		TLObject reviewed = newOwnProject(REVIEWED);

		becomeUser(_responsible);
		assertAllowed(creationState(tag, TASKS, null, _project));
		assertRefused(COMPLETED_REASON, creationState(tag, TASKS, null, completed));
		assertRefused(COMPLETED_REASON, creationState(tag, null, null, completed));
		assertRefused(COMPLETED_REASON, creationState(tag, TASKS, OTHER_COMMAND, completed));
		assertAllowed(creationState(tag, TASKS, END_REVIEW, completed));

		assertRefused(REVIEW_REASON, creationState(tag, TASKS, null, reviewed));
		assertAllowed(creationState(tag, null, null, reviewed));
		assertAllowed(creationState(tag, TASKS, END_REVIEW, reviewed));

		becomeUser(_root);
		assertAllowed(creationState(tag, TASKS, null, draft(PROJECT, COMPLETED)));
		assertAllowed(creationState(tag, null, null, null));
	}

	/**
	 * The state of a command creating a task by the action with the given tag in the given container.
	 */
	private ExecutableState creationState(String tag, String reference, String commandId, TLObject container)
			throws ConfigurationException {
		_object.set(container);
		return commandState(DRAFT_CHANNEL, "<" + tag + " type='" + qualified(TASK) + "' container='" + CHANNEL + "'"
			+ (reference == null ? "" : " reference='" + reference + "'") + commandId(commandId) + "/>");
	}

	/**
	 * The access of a command writing the project in {@link #CHANNEL}.
	 */
	private static String operation(String commandId) {
		return "<access><operation name='Write' object='$object' type='" + qualified(PROJECT) + "'"
			+ commandId(commandId) + "/></access>";
	}

	/**
	 * The access of a command creating a task in the project in {@link #CHANNEL}.
	 */
	private static String create(String reference, String commandId) {
		return "<access><create type='" + qualified(TASK) + "' in='$object'"
			+ (reference == null ? "" : " reference='" + qualified(PROJECT) + "#" + reference + "'")
			+ commandId(commandId) + "/></access>";
	}

	private static String deleteAction(String commandId) {
		return "<" + DeleteObjectAction.Config.TAG_NAME + commandId(commandId) + "/>";
	}

	private static String commandId(String commandId) {
		return commandId == null ? "" : " " + WithCommandId.COMMAND_ID + "='" + commandId + "'";
	}

	private static TLObject draft(String typeName, String name) {
		TLObject result = TransientObjectFactory.INSTANCE.createObject(type(typeName));
		result.tUpdateByName(NAME, name);
		return result;
	}

	/**
	 * The state of a command with the given content (access and actions) and the given input value.
	 */
	private ExecutableState state(String content, Object input) throws ConfigurationException {
		_object.set(input);
		return commandState(CHANNEL, content);
	}

	private ExecutableState commandState(String inputs, String content) throws ConfigurationException {
		DefaultInstantiationContext context = new DefaultInstantiationContext(TestCommandApproval.class);
		Map<String, ConfigurationDescriptor> descriptors = new HashMap<>();
		descriptors.put(GENERIC_COMMAND, TypedConfiguration.getConfigurationDescriptor(GenericViewCommand.Config.class));
		ConfigurationReader reader = new ConfigurationReader(context, descriptors);
		reader.setSource(CharacterContents.newContent(
			"<" + GENERIC_COMMAND + " inputs='" + inputs + "'>" + content + "</" + GENERIC_COMMAND + ">"));
		GenericViewCommand.Config config = (GenericViewCommand.Config) reader.read();
		context.checkErrors();
		ViewCommand command = context.getInstance(config);
		context.checkErrors();

		ViewCommandModel model = ViewCommandModel.forCommand(_context, command, config);
		model.attach(null);
		try {
			return model.getExecutableState();
		} finally {
			model.detach();
		}
	}

	private static void assertAllowed(ExecutableState state) {
		assertTrue("Expected an executable command, got: " + state, state.isExecutable());
	}

	private static void assertHidden(ExecutableState state) {
		assertTrue("Expected a hidden command, got: " + state, state.isHidden());
	}

	/**
	 * Asserts that an approval rule disables the command, giving its reason.
	 */
	private static void assertRefused(String expectedReason, ExecutableState state) {
		assertTrue("Expected a disabled command, got: " + state, state.isDisabled());
		assertEquals(expectedReason, Resources.getInstance(Locale.ENGLISH).getString(state.getI18NReasonKey()));
	}

	/**
	 * Asserts that the access rights disable the command.
	 */
	private static void assertDenied(String expectedReasonKey, ExecutableState state) {
		assertTrue("Expected a disabled command, got: " + state, state.isDisabled());
		assertEquals(expectedReasonKey, state.getI18NReasonKey().getKey());
	}

	/**
	 * The test suite.
	 */
	public static Test suite() {
		return suiteWith(TestCommandApproval.class, TypeIndex.Module.INSTANCE, CommandCliqueService.Module.INSTANCE);
	}

}
