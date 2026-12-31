/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.activity;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.execution.AgentExecutionStore.SessionKind;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.config.misc.DescendingConfigurationItemVisitor;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.layout.provider.MetaLabelProvider;
import com.top_logic.layout.provider.MetaResourceProvider;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.state.TextState;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.ViewElement;
import com.top_logic.layout.view.ViewLoader;
import com.top_logic.layout.view.channel.ChannelConfig;
import com.top_logic.layout.view.channel.ChannelFactory;
import com.top_logic.layout.view.channel.ChannelRef;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.command.CommandCliqueService;
import com.top_logic.layout.view.command.ConfirmAction;
import com.top_logic.layout.view.command.GenericViewCommand;
import com.top_logic.layout.view.command.ViewCommand;
import com.top_logic.layout.view.command.ViewCommandModel;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.table.ColumnType;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.tool.boundsec.manager.AccessManager;
import com.top_logic.tool.execution.ExecutableState;
import com.top_logic.util.Resources;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.error.TopLogicException;
import com.top_logic.util.model.ModelService;

/**
 * Tests the view of the sessions in the administration: the command deleting sessions - whom it is
 * offered to, and what is selected afterwards -, and the names of the sessions, which are texts of a
 * user or of a model.
 */
public class TestSessionsView extends BasicTestCase {

	private static final String VIEW = "/WEB-INF/views/tl-ai-core/admin/activity/sessions.view.xml";

	/** The command deleting the selected sessions. */
	private static final String DELETE = "delete-sessions";

	/** The channel holding the selected sessions. */
	private static final String SELECTION = "sessions";

	/** The channel holding the session the details show. */
	private static final String SINGLE = "session";

	private static Person owner;

	private static Person other;

	private AgentExecutionStore _store;

	private ViewContext _context;

	private ViewCommand.Config _config;

	private ViewCommandModel _delete;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_store = AgentExecutionStore.getInstance();
		if (owner == null) {
			owner = TestPerson.createPerson("sessions-view-owner");
			other = TestPerson.createPerson("sessions-view-other");
		}
		_context = new DefaultViewContext(
			new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test")));
		ViewElement.Config view = (ViewElement.Config) ViewLoader.loadConfig(VIEW);
		DefaultInstantiationContext instantiation = new DefaultInstantiationContext(TestSessionsView.class);
		for (ChannelConfig channelConfig : view.getChannels()) {
			ChannelFactory factory = (ChannelFactory) instantiation.getInstance(channelConfig);
			instantiation.checkErrors();
			ViewChannel channel = factory.createChannel(_context);
			_context.registerChannel(channelConfig.getName(), channel);
			factory.bindChannel(_context, channel);
		}
		_config = command(view);
		ViewCommand command = instantiation.getInstance(_config);
		instantiation.checkErrors();
		_delete = ViewCommandModel.forCommand(_context, command, _config);
	}

	/** An administrator deletes sessions of any kind and of any account, also one without owner. */
	public void testAdministratorDeletesSeveral() {
		AgentSession chat = session(SessionKind.CHAT, owner);
		AgentSession background = session(SessionKind.BACKGROUND, other);
		AgentSession script = session(SessionKind.SCRIPT, null);
		AgentSession kept = session(SessionKind.SCRIPT, null);
		channel(SELECTION).set(Set.of(chat, background, script));
		assertNull("Several sessions have no details.", channel(SINGLE).get());

		as(root(), () -> {
			assertSame(ExecutableState.EXECUTABLE, state());
			_delete.perform(_context);
		});
		HistoryUtils.updateSessionRevision();

		for (AgentSession session : List.of(chat, background, script)) {
			assertFalse(session.tValid());
		}
		assertTrue(kept.tValid());
		assertEquals("Nothing is selected.", 0, selected());
		assertNull(channel(SINGLE).get());
		_store.deleteSession(kept);
	}

	/** One selected session is shown in the details, and deleting it empties them. */
	public void testDeleteOne() {
		AgentSession session = session(SessionKind.BACKGROUND, owner);
		// A command of another view shows a session through this channel.
		channel(SINGLE).set(session);
		assertEquals(1, selected());
		assertEquals(session, channel(SINGLE).get());

		as(root(), () -> _delete.perform(_context));
		HistoryUtils.updateSessionRevision();

		assertFalse(session.tValid());
		assertEquals(0, selected());
		assertNull(channel(SINGLE).get());
	}

	/** Without a selection, there is nothing to delete. */
	public void testNothingSelected() {
		as(root(), () -> assertTrue(state().isDisabled()));
	}

	/**
	 * An account that may not write one of the sessions is told so, and a request it sends nonetheless
	 * deletes nothing.
	 */
	public void testRefusedForOthers() {
		AgentSession own = session(SessionKind.BACKGROUND, other);
		AgentSession foreign = session(SessionKind.BACKGROUND, owner);
		channel(SELECTION).set(Set.of(own, foreign));

		as(other, () -> {
			ExecutableState state = state();
			assertFalse(state.isExecutable());
			if (!state.isHidden()) {
				String reason = Resources.getInstance(Locale.ENGLISH).getString(state.getI18NReasonKey());
				assertFalse("The refusal has a reason.", reason.isBlank());
			}
			try {
				_delete.perform(_context);
				fail("Refused on the server as well.");
			} catch (TopLogicException expected) {
				// The refusal, which the view shows.
			}
		});
		HistoryUtils.updateSessionRevision();

		assertTrue(own.tValid());
		assertTrue(foreign.tValid());
		_store.deleteSession(own);
		_store.deleteSession(foreign);
	}

	/** The question before deleting names the invisible characters in the name of the session. */
	public void testQuestionMarksInvisibleCharacters() {
		ConfirmAction.Config question = null;
		for (PolymorphicConfiguration<?> action : ((GenericViewCommand.Config) _config).getActions()) {
			if (action instanceof ConfirmAction.Config confirm) {
				question = confirm;
			}
		}
		assertNotNull(question);
		assertTrue(question.getMarkInvisible());
	}

	/**
	 * The name and the title of a session name their invisible characters in the columns and in the
	 * details, and so does a reference to the session.
	 */
	public void testNamesMarkInvisibleCharacters() {
		AgentSession session = session(SessionKind.CHAT, owner);
		_store.updateTitle(session, "invoice\u202Efdp.exe");
		HistoryUtils.updateSessionRevision();

		for (String name : List.of(AgentSession.DISPLAY_NAME_ATTR, AgentSession.TITLE_ATTR)) {
			TLStructuredTypePart part = session.tType().getPart(name);
			FieldControlService controls = FieldControlService.getInstance();
			ReactControl cell = controls.createDisplayControl(_context, ColumnType.of(part), session.tValue(part));
			assertTrue(name, cell.stateAsJSON().contains(TextState.MARK_INVISIBLE__PROP));
			ReactControl field =
				controls.createFieldControl(_context, part, controls.createModel(session, part, null));
			assertTrue(name, field.stateAsJSON().contains(TextState.MARK_INVISIBLE__PROP));
		}
		assertEquals("invoiceU+202Efdp.exe", MetaLabelProvider.INSTANCE.getLabel(session));
		assertEquals("invoiceU+202Efdp.exe", MetaResourceProvider.INSTANCE.getLabel(session));
		_store.deleteSession(session);
	}

	private AgentSession session(SessionKind kind, Person account) {
		AgentSession result = _store.createSession(kind, account, "sessions-view");
		HistoryUtils.updateSessionRevision();
		return result;
	}

	private ExecutableState state() {
		_delete.attach(null);
		try {
			return _delete.getExecutableState();
		} finally {
			_delete.detach();
		}
	}

	private ViewChannel channel(String name) {
		return _context.resolveChannel(new ChannelRef(name));
	}

	/** The number of selected sessions. */
	private int selected() {
		Object value = channel(SELECTION).get();
		return value == null ? 0 : value instanceof Set<?> set ? set.size() : 1;
	}

	private static Person root() {
		return PersonManager.getManager().getRoot();
	}

	/** Runs the job with the rights of the given account. */
	private static void as(Person account, Runnable job) {
		ThreadContext.<Void, RuntimeException, RuntimeException> withSecurityChecks(true, () -> {
			TLContextManager.inPersonContext(account, job::run);
			return null;
		});
	}

	/** The configuration of the command {@link #DELETE}. */
	private static ViewCommand.Config command(ConfigurationItem view) {
		List<ViewCommand.Config> found = new ArrayList<>();
		new DescendingConfigurationItemVisitor() {
			@Override
			public void handleProperties(ConfigurationItem config) {
				if (config instanceof ViewCommand.Config command && DELETE.equals(command.getName())) {
					found.add(command);
				}
				super.handleProperties(config);
			}

			@Override
			protected void handlePlainProperty(ConfigurationItem config, PropertyDescriptor property) {
				// Holds no command.
			}
		}.handleProperties(view);
		assertEquals("The view has the command.", 1, found.size());
		return found.get(0);
	}

	/** The suite, with the model, the access rights and what the scripts of the view need. */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(
				new TestSuite(TestSessionsView.class),
				ModelService.Module.INSTANCE,
				AccessManager.Module.INSTANCE,
				SecurityConfigurationService.Module.INSTANCE,
				SearchBuilder.Module.INSTANCE,
				CommandCliqueService.Module.INSTANCE,
				LabelProviderService.Module.INSTANCE,
				FieldControlService.Module.INSTANCE,
				AgentExecutionStore.Module.INSTANCE));
	}

}
