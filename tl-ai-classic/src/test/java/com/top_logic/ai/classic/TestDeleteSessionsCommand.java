/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.classic;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Predicate;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.AssertProtocol;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.execution.AgentExecutionStore.SessionKind;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.ai.core.scripting.I18NConstants;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.config.misc.DescendingConfigurationItemVisitor;
import com.top_logic.basic.html.SafeHTML;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.util.ResKey;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.editor.DynamicComponentService;
import com.top_logic.layout.processor.LayoutResolver;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.layout.table.component.TableComponent;
import com.top_logic.mig.html.layout.ComponentConfigurationBuilder;
import com.top_logic.mig.html.layout.LayoutStorage;
import com.top_logic.model.search.expr.query.QueryExecutor;
import com.top_logic.model.search.providers.CommandHandlerByExpression;
import com.top_logic.model.search.providers.TransformLinkingByExpression;
import com.top_logic.tool.boundsec.CommandHandlerFactory;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.tool.boundsec.manager.AccessManager;
import com.top_logic.tool.boundsec.simple.CommandGroupRegistry;
import com.top_logic.tool.execution.ExecutabilityCheck;
import com.top_logic.tool.execution.ExecutableState;
import com.top_logic.util.Resources;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.model.ModelService;

/**
 * The command that deletes sessions in the agent activity monitor, as its layout configures it.
 */
public class TestDeleteSessionsCommand extends BasicTestCase {

	private static final String LAYOUT = "tl-ai-core/admin/agentActivity/agentActivityView.layout.xml";

	private static final String DETAIL_LAYOUT = "tl-ai-core/admin/agentActivity/sessionDetail.layout.xml";

	private static final String TABLE = "aiSessionsTable";

	private static final String COMMAND = "deleteSessions";

	/** Made once: no test here changes an account. */
	private static Person anna;

	private static Person ben;

	private AgentExecutionStore _store;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_store = AgentExecutionStore.getInstance();
		if (anna == null) {
			anna = TestPerson.createPerson("delete-sessions-anna");
			ben = TestPerson.createPerson("delete-sessions-ben");
		}
	}

	/** The selected sessions are deleted, and no other one. */
	public void testTheSelectedSessionsAreDeleted() {
		AgentSession first = session(anna, "First");
		AgentSession second = session(anna, "Second");
		AgentSession other = session(anna, "Other");
		CommandHandlerByExpression.Config command = command();
		assertFalse("The function commits itself, on another thread.", command.isInTransaction());
		QueryExecutor operation = QueryExecutor.compile(command.getOperation());

		as(anna, () -> operation.execute(Set.of(first, second)));
		HistoryUtils.updateSessionRevision();

		assertFalse(first.tValid());
		assertFalse(second.tValid());
		assertTrue(other.tValid());
	}

	/** The command asks for the Write right on each selected session, as the function it calls does. */
	public void testTheRightOnEverySessionDecides() {
		AgentSession own = session(anna, "Own");
		AgentSession foreign = session(ben, "Foreign");

		as(anna, () -> {
			assertTrue(state(Set.of(own)).isExecutable());
			ExecutableState mixed = state(Set.of(own, foreign));
			assertTrue(mixed.isDisabled());
			assertEquals(I18NConstants.ERROR_SESSION_WRITE_DENIED, mixed.getI18NReasonKey());
		});
	}

	/** The question names a single session, and counts several, in both languages. */
	public void testTheConfirmation() {
		AgentSession first = session(anna, "First");
		AgentSession second = session(anna, "Second");

		for (Locale locale : List.of(Locale.ENGLISH, Locale.GERMAN)) {
			assertContains("First", confirmation(locale, Set.of(first)));
			assertContains("2 ", confirmation(locale, Set.of(first, second)));
		}
	}

	/** The question names an invisible character in the name of the session. */
	public void testTheConfirmationNamesInvisibleCharacters() {
		AgentSession session = session(anna, "invoice\u202Efdp.exe");

		assertContains("invoiceU+202Efdp.exe", confirmation(Locale.ENGLISH, Set.of(session)));
	}

	/** The table selects several sessions, and the details show a single one only. */
	public void testSelection() {
		AgentSession first = session(anna, "First");
		AgentSession second = session(anna, "Second");
		TableComponent.Config table =
			find(LAYOUT, TableComponent.Config.class, config -> TABLE.equals(config.getName().localName()));
		assertTrue(table.getSelectionModelFactory().newSelectionModel().isMultiSelectionSupported());

		QueryExecutor details = QueryExecutor.compile(
			find(DETAIL_LAYOUT, TransformLinkingByExpression.Config.class, config -> true).getFunction());
		as(anna, () -> {
			assertEquals(first, details.execute(Set.of(first), null));
			assertNull(details.execute(Set.of(first, second), null));
			assertNull(details.execute(Set.of(), null));
			assertNull(details.execute(null, first));
		});
	}

	private static String confirmation(Locale locale, Set<AgentSession> selection) {
		ResKey key =
			instance(command().getConfirmation()).getConfirmation(null, null, selection, Collections.emptyMap());
		return Resources.getInstance(locale).getString(key);
	}

	/** The decision of the rules with a script; the others need the table. */
	private static ExecutableState state(Set<AgentSession> selection) {
		for (PolymorphicConfiguration<? extends ExecutabilityCheck> rule : command().getExecutability()) {
			if (rule.descriptor().getProperty("is-executable") != null) {
				return instance(rule).isExecutable(null, selection, Collections.emptyMap());
			}
		}
		throw new AssertionError("The command has no scripted rule.");
	}

	private static CommandHandlerByExpression.Config command() {
		return find(LAYOUT, CommandHandlerByExpression.Config.class, config -> COMMAND.equals(config.getId()));
	}

	private static <T> T instance(PolymorphicConfiguration<T> config) {
		return new DefaultInstantiationContext(TestDeleteSessionsCommand.class).getInstance(config);
	}

	/** The first matching part of the configuration of a layout. */
	private static <C extends ConfigurationItem> C find(String layoutKey, Class<C> type, Predicate<C> filter) {
		AssertProtocol log = new AssertProtocol();
		List<BinaryData> layout = LayoutStorage.readLayouts(log).get(layoutKey);
		InstantiationContext context = new DefaultInstantiationContext(log);
		ComponentConfigurationBuilder builder = new ComponentConfigurationBuilder();
		builder.setContext(context);
		builder.setLayoutResolver(LayoutResolver.newRuntimeResolver(log, ThemeFactory.getTheme()));
		builder.setOverlays(layout);
		builder.setLayoutName(layoutKey);
		builder.setLayoutScope(layoutKey);
		Finder<C> finder = new Finder<>(type, filter);
		try {
			finder.handleProperties(builder.build().get());
		} catch (Exception ex) {
			throw new AssertionError("Cannot read " + layoutKey, ex);
		}
		List<C> result = finder.found();
		assertFalse("Not found in " + layoutKey + ": " + type.getName(), result.isEmpty());
		return result.get(0);
	}

	/** Collects the parts of a configuration that match. */
	private static final class Finder<C extends ConfigurationItem> extends DescendingConfigurationItemVisitor {

		private final Class<C> _type;

		private final Predicate<C> _filter;

		private final List<C> _found = new ArrayList<>();

		Finder(Class<C> type, Predicate<C> filter) {
			_type = type;
			_filter = filter;
		}

		List<C> found() {
			return _found;
		}

		@Override
		protected void handleProperties(ConfigurationItem config) {
			if (config == null) {
				return;
			}
			if (_type.isInstance(config) && _filter.test(_type.cast(config))) {
				_found.add(_type.cast(config));
			}
			super.handleProperties(config);
		}

		@Override
		protected void handlePlainProperty(ConfigurationItem config, PropertyDescriptor property) {
			// Holds no configuration.
		}
	}

	private AgentSession session(Person owner, String title) {
		AgentSession result = _store.createSession(SessionKind.CHAT, owner, title);
		HistoryUtils.updateSessionRevision();
		return result;
	}

	private static void as(Person account, Runnable job) {
		TLContextManager.inPersonContext(account, job::run);
	}

	/** The suite, with the services a layout is read with and the shipped access policy. */
	public static Test suite() {
		Test test = ServiceTestSetup.createSetup(new TestSuite(TestDeleteSessionsCommand.class),
			ThemeFactory.Module.INSTANCE,
			DynamicComponentService.Module.INSTANCE,
			SafeHTML.Module.INSTANCE,
			CommandGroupRegistry.Module.INSTANCE,
			CommandHandlerFactory.Module.INSTANCE,
			ModelService.Module.INSTANCE,
			LabelProviderService.Module.INSTANCE,
			AccessManager.Module.INSTANCE,
			SecurityConfigurationService.Module.INSTANCE,
			AgentExecutionStore.Module.INSTANCE);
		return PersonManagerSetup.createPersonManagerSetup(test);
	}
}
