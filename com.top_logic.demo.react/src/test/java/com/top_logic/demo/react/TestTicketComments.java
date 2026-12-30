/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.demo.react;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;

import junit.framework.Test;

import test.com.top_logic.layout.react.control.CommandFailures;
import test.com.top_logic.layout.view.model.CommittedModelChanges;
import test.com.top_logic.layout.view.model.CommittedModelChanges.ScopedReactContext;
import test.com.top_logic.model.search.expr.AbstractSearchExpressionTest;

import com.top_logic.base.locking.LockService;
import com.top_logic.basic.json.JSON;
import com.top_logic.element.model.DynamicModelService;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.layout.basic.ThemeImage;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.button.MessageButtonType;
import com.top_logic.layout.react.control.button.ReactButtonControl;
import com.top_logic.layout.react.control.overlay.ReactDialogManagerControl;
import com.top_logic.layout.react.servlet.DeliveryScope;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.state.ButtonState;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.ViewLoader;
import com.top_logic.layout.view.command.CommandCliqueService;
import com.top_logic.layout.view.command.OpenDialogAction;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.mig.html.layout.GlobalModelEventForwarder;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.Resources;
import com.top_logic.util.error.TopLogicException;

/**
 * Test of deleting comments in the conversation of a ticket, the view
 * <code>board/ticket-detail.view.xml</code>: a confirmed deletion takes place, or its reason is
 * told.
 */
@SuppressWarnings("javadoc")
public class TestTicketComments extends AbstractSearchExpressionTest {

	private static final String VIEW = "board/ticket-detail.view.xml";

	private static final String TICKET_TYPE = "demo.tickets:Ticket";

	private static final String COMMENT_TYPE = "demo.tickets:Comment";

	private static final String NAME = "name";

	private static final String COMMENTS = "comments";

	private static final String CONTENT = "content";

	private static final ThemeImage DELETE_ICON = ThemeImage.icon("css:bi bi-trash");

	/** How often the reported sequence is repeated. */
	private static final int ROUNDS = 25;

	private SSEUpdateQueue _sseQueue;

	/** Delivers the committed changes to the window. */
	private GlobalModelEventForwarder _scope;

	private ReactDialogManagerControl _dialogs;

	private TLObject _ticket;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_sseQueue = new SSEUpdateQueue();
		_scope = CommittedModelChanges.modelScope();
		ViewContext page = new DefaultViewContext(new ScopedReactContext(_scope, _sseQueue));
		_dialogs = new ReactDialogManagerControl(page);
		inTransaction(() -> {
			_ticket = create(TICKET_TYPE);
			_ticket.tUpdateByName(NAME, "Dark mode");
		});
		interaction(() -> OpenDialogAction.openDialog(page, ViewLoader.fullPath(VIEW), false,
			Map.of("ticket", _ticket), List.of()));
		interaction(() -> {
			_dialogs.attach();
			// Displays the content.
			_dialogs.stateAsJSON();
		});
	}

	@Override
	protected void tearDown() throws Exception {
		_dialogs.cleanupTree();
		_sseQueue.shutdown();
		inTransaction(() -> _ticket.tDelete());
		super.tearDown();
	}

	/** Two comments are added, the deletion of the first one is declined, asked again and confirmed. */
	public void testDeleteAfterDeclining() throws Exception {
		for (int round = 0; round < ROUNDS; round++) {
			TLObject first = addComment();
			TLObject second = addComment();
			assertEquals(2, deleteButtons().size());

			click(deleteButtons().get(0));
			assertNull(answer(MessageButtonType.NO));
			assertEquals(List.of(first, second), List.copyOf(comments()));

			click(deleteButtons().get(0));
			assertNull(answer(MessageButtonType.YES));
			assertEquals("Round " + round, List.of(second), List.copyOf(comments()));
			assertEquals("The list follows.", 1, deleteButtons().size());

			click(deleteButtons().get(0));
			assertNull(answer(MessageButtonType.YES));
			assertEquals(List.of(), List.copyOf(comments()));
			assertEquals(0, deleteButtons().size());
		}
	}

	/** Comments added while the question is open do not stop the deletion. */
	public void testDeleteWhileOthersComment() throws Exception {
		addComment();
		click(deleteButtons().get(0));
		TLObject second = addComment();
		assertEquals(2, deleteButtons().size());

		assertNull(answer(MessageButtonType.YES));

		assertEquals(List.of(second), List.copyOf(comments()));
	}

	/** The user confirming the deletion of a comment somebody else has deleted is told so. */
	public void testDeletedMeanwhile() throws Exception {
		TLObject first = addComment();
		TLObject second = addComment();
		click(deleteButtons().get(0));
		inTransaction(first::tDelete);
		synchronize();

		assertNotNull("The reason is told.", answer(MessageButtonType.YES));

		assertEquals(List.of(second), List.copyOf(comments()));
	}

	private TLObject addComment() {
		TLObject[] result = { null };
		inTransaction(() -> {
			result[0] = create(COMMENT_TYPE);
			result[0].tUpdateByName(CONTENT, "text");
			_ticket.tAddByName(COMMENTS, result[0]);
		});
		synchronize();
		return result[0];
	}

	private Collection<?> comments() {
		return (Collection<?>) _ticket.tValueByName(COMMENTS);
	}

	/** The buttons deleting a comment, in the order of the comments. */
	private List<ReactButtonControl> deleteButtons() throws Exception {
		List<ReactButtonControl> result = new ArrayList<>();
		for (ReactButtonControl button : buttons(_dialogs.displayedChildren().get(0))) {
			if (DELETE_ICON.toEncodedForm().equals(state(button).get(ButtonState.IMAGE__PROP))) {
				result.add(button);
			}
		}
		return result;
	}

	/** Answers the open question, giving the failure shown to the user, <code>null</code> for none. */
	private TopLogicException answer(MessageButtonType type) throws Exception {
		assertEquals("The user is asked.", 2, _dialogs.displayedChildren().size());
		String label = Resources.getInstance().getString(type.getButtonLabelKey());
		for (ReactButtonControl button : buttons(_dialogs.displayedChildren().get(1))) {
			if (label.equals(state(button).get(ButtonState.LABEL__PROP))) {
				TopLogicException failure = click(button);
				assertEquals("The question is closed.", 1, _dialogs.displayedChildren().size());
				return failure;
			}
		}
		throw new AssertionError("No button " + label);
	}

	private TopLogicException click(ReactButtonControl button) {
		TopLogicException[] failure = { null };
		interaction(() -> failure[0] = CommandFailures.outcome(
			() -> button.executeClientCommand(ReactButtonControl.CMD_CLICK, Map.of())));
		return failure[0];
	}

	private static Map<?, ?> state(ReactControl control) throws Exception {
		return (Map<?, ?>) JSON.fromString(control.stateAsJSON());
	}

	private static List<ReactButtonControl> buttons(ReactControl root) {
		List<ReactButtonControl> result = new ArrayList<>();
		collectButtons(root, result);
		return result;
	}

	private static void collectButtons(ReactControl control, List<ReactButtonControl> result) {
		if (control instanceof ReactButtonControl button) {
			result.add(button);
		}
		for (ReactControl child : control.displayedChildren()) {
			collectButtons(child, result);
		}
	}

	/** Lets the window follow the committed changes. */
	private void synchronize() {
		interaction(() -> {
			// Nothing but following the changes.
		});
	}

	private void interaction(Runnable action) {
		DeliveryScope.enter();
		try {
			action.run();
			_scope.synthesizeModelEvents();
		} finally {
			DeliveryScope.exit();
		}
	}

	private static void inTransaction(Runnable change) {
		try (Transaction tx = kb().beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
			change.run();
			tx.commit();
		}
	}

	private static TLObject create(String typeName) {
		TLClass type = (TLClass) TLModelUtil.findType(typeName);
		return DynamicModelService.getFactoryFor(type.getModule().getName()).createObject(type);
	}

	public static Test suite() {
		return suite(TestTicketComments.class, ColumnProviderService.Module.INSTANCE,
			FieldControlService.Module.INSTANCE, LockService.Module.INSTANCE, CommandCliqueService.Module.INSTANCE,
			ThemeFactory.Module.INSTANCE);
	}

}
