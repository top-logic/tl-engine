/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.model.search.react;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Supplier;

import junit.framework.Test;

import test.com.top_logic.TLTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;
import test.com.top_logic.model.search.expr.AbstractSearchExpressionTest;

import com.top_logic.base.security.device.TLSecurityDeviceManager;
import com.top_logic.basic.config.ConfigurationDescriptor;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.service.HistoryManager;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.command.ActionArguments;
import com.top_logic.layout.view.command.ActionScope;
import com.top_logic.layout.view.command.CommandArguments;
import com.top_logic.layout.view.command.Continuation;
import com.top_logic.layout.view.command.GenericViewCommand;
import com.top_logic.layout.view.command.ViewAction;
import com.top_logic.layout.view.command.ViewActionChain;
import com.top_logic.model.TLObject;
import com.top_logic.model.search.react.EvaluateDynamicScriptAction;
import com.top_logic.model.search.react.EvaluateScriptAction;
import com.top_logic.tool.boundsec.manager.AccessManager;
import com.top_logic.util.Resources;
import com.top_logic.util.error.ErrorReporting;
import com.top_logic.util.error.TopLogicException;

/**
 * Tests the commit messages of the changes {@link EvaluateScriptAction} and
 * {@link EvaluateDynamicScriptAction} perform, what they report if a change is refused, and that a
 * script that cannot be read changes nothing.
 *
 * <p>
 * Each test asserts the message stored with the revision the change is committed in. The tests use
 * the type {@value #ITEM} of the test model of this module.
 * </p>
 */
public class TestScriptActionCommitMessage extends AbstractSearchExpressionTest {

	/** The test type the scripts change. */
	private static final String ITEM = "TestScriptActions:Item";

	/** The TL-Script literal of the name attribute of an {@link #ITEM}. */
	private static final String NAME_ATTRIBUTE = "`" + ITEM + "#name`";

	/** The name of the item before a change, which the commit message names. */
	private static final String ORIGINAL = "item";

	/** Tag name of a {@link GenericViewCommand} in the test configurations. */
	private static final String COMMAND = "generic-command";

	/** Tag name of an {@link EvaluateScriptAction} in the test configurations. */
	private static final String EVALUATE = "evaluate-script";

	/** The English label of the command in the test configurations. */
	private static final String LABEL = "Rename";

	/** A function renaming its argument. */
	private static final String RENAME_FUNCTION = "x -> $x.set(" + NAME_ATTRIBUTE + ", 'renamed')";

	/** A script renaming the main argument of a command without inputs. */
	private static final String RENAME =
		"$" + CommandArguments.DEFAULT_ARGUMENT + ".set(" + NAME_ATTRIBUTE + ", 'renamed')";

	private ViewContext _context;

	private TLObject _item;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_context = new DefaultViewContext(null);
		_item = newObject(ITEM, ORIGINAL);
	}

	@Override
	protected void tearDown() throws Exception {
		_item = null;
		_context = null;
		super.tearDown();
	}

	@Override
	protected boolean checksSecurity() {
		return true;
	}

	@Override
	protected Person initialUser() {
		return PersonManager.getManager().getRoot();
	}

	/**
	 * Without a configured message, an evaluation is committed with a message naming the label of
	 * the command and its main argument.
	 */
	public void testEvaluateDefault() throws Exception {
		GenericViewCommand command = (GenericViewCommand) instantiate(COMMAND, GenericViewCommand.Config.class,
			"<" + COMMAND + "><label><en>" + LABEL + "</en></label><" + EVALUATE + " script=\"" + RENAME + "\"/></"
				+ COMMAND + ">");

		command.execute(_context, _item);

		assertEquals("renamed", _item.tValueByName("name"));
		assertLastMessage("Performed operation \"" + LABEL + "\" on \"" + ORIGINAL + "\".");
	}

	/**
	 * A configured message is filled with the label of the default argument of the chain.
	 */
	public void testEvaluateCustom() throws Exception {
		ViewAction action = (ViewAction) instantiate(EVALUATE, EvaluateScriptAction.Config.class,
			"<" + EVALUATE + " script=\"" + RENAME + "\"><commitMessage><en>Renamed {0}</en></commitMessage></"
				+ EVALUATE + ">");

		ViewActionChain.run(_context, List.of(action), ActionArguments.of(CommandArguments.DEFAULT_ARGUMENT, _item),
			null);

		assertEquals("renamed", _item.tValueByName("name"));
		assertLastMessage("Renamed " + ORIGINAL);
	}

	/**
	 * A script of the TL-Script console is committed with a message naming the script.
	 */
	public void testConsoleDefault() throws Exception {
		String source = "all(`" + ITEM + "`).foreach(" + RENAME_FUNCTION + ")";
		runConsole(source);

		assertEquals("renamed", _item.tValueByName("name"));
		assertLastMessage("Executed custom script: " + source);
	}

	/**
	 * A script of the TL-Script console with content after its end is refused with the place of that
	 * content, before anything of it runs.
	 */
	public void testConsoleRefusesContentAfterTheEnd() throws Exception {
		String script = "all(`" + ITEM + "`).foreach(" + RENAME_FUNCTION + ")";
		try {
			runConsole(script + ")");
			fail("Must not be accepted.");
		} catch (TopLogicException ex) {
			String message = Resources.getInstance(Locale.ENGLISH).getString(ex.getErrorKey());
			assertTrue(message, message.contains("line 1 column " + (script.length() + 1) + ":"));
		}
		assertEquals(ORIGINAL, _item.tValueByName("name"));
	}

	private void runConsole(String source) throws ConfigurationException {
		EvaluateDynamicScriptAction.Config config =
			TypedConfiguration.newConfigItem(EvaluateDynamicScriptAction.Config.class);
		DefaultInstantiationContext context = new DefaultInstantiationContext(TestScriptActionCommitMessage.class);
		ViewAction console = context.getInstance(config);
		context.checkErrors();
		ViewActionChain.run(_context, List.of(console), ActionArguments.of("source", source), null);
	}

	/**
	 * If a step of the script was rolled back, the user is told its reason, and the failure is no internal
	 * error.
	 */
	public void testReasonOfARolledBackStep() throws Exception {
		TopLogicException refusal = failure(() -> {
			try (Transaction step = kb().beginTransaction(ResKey.text("Step"))) {
				_item.tUpdateByName("name", "changed");
				step.rollback(ResKey.text("The name is reserved."), null);
			}
			return null;
		});

		String message = Resources.getInstance(Locale.ENGLISH).getString(refusal.getErrorKey());
		assertContains("The name is reserved.", message);
		assertFalse(message, message.contains("Failure stack trace"));
		assertFalse(ErrorReporting.isInternalError(refusal));
		assertEquals(ORIGINAL, _item.tValueByName("name"));
	}

	/** A script that fails for an internal reason is an internal error. */
	public void testInternalFailure() throws Exception {
		assertTrue(ErrorReporting.isInternalError(failure(() -> {
			throw new IllegalStateException("Broken invariant.");
		})));
	}

	/** The failure of the console if a script does the given in the transaction of the console. */
	private TopLogicException failure(Supplier<Object> script) {
		EvaluateDynamicScriptAction console = new EvaluateDynamicScriptAction(
			new DefaultInstantiationContext(TestScriptActionCommitMessage.class),
			TypedConfiguration.newConfigItem(EvaluateDynamicScriptAction.Config.class)) {
			@Override
			public void execute(ReactContext context, ActionArguments arguments, Continuation continuation) {
				continuation.resume(evaluate(script, "script"));
			}
		};
		try {
			console.execute(_context, ActionArguments.of("source", "script"), new Continuation() {
				@Override
				public void resume(Object value) {
					fail("The script must fail.");
				}

				@Override
				public void abort() {
					fail("The script must fail.");
				}

				@Override
				public void onAbort(Runnable compensation) {
					// Nothing to compensate.
				}
			});
		} catch (TopLogicException ex) {
			return ex;
		}
		throw new AssertionError("The script must fail.");
	}

	private static Object instantiate(String rootTag, Class<?> rootConfig, String xml) throws ConfigurationException {
		DefaultInstantiationContext context = new DefaultInstantiationContext(TestScriptActionCommitMessage.class);
		Map<String, ConfigurationDescriptor> descriptors = new HashMap<>();
		descriptors.put(rootTag, TypedConfiguration.getConfigurationDescriptor(rootConfig));
		ConfigurationReader reader = new ConfigurationReader(context, descriptors);
		reader.setSource(CharacterContents.newContent(xml));
		PolymorphicConfiguration<?> config = (PolymorphicConfiguration<?>) reader.read();
		context.checkErrors();
		Object result = ActionScope.single(CommandArguments.DEFAULT_ARGUMENT).bind(context).getInstance(config);
		context.checkErrors();
		return result;
	}

	private static void assertLastMessage(String expected) {
		HistoryManager history = kb().getHistoryManager();
		ResKey log = history.getRevision(history.getLastRevision()).getLog();
		assertEquals(expected, Resources.getInstance(Locale.ENGLISH).getString(log));
	}

	/**
	 * The test suite.
	 */
	public static Test suite() {
		return TLTestSetup.createTLTestSetup(KBSetup.getSingleKBTest(TestScriptActionCommitMessage.class,
			ServiceTestSetup.createStarterFactoryForModules(getModules(
				TypeIndex.Module.INSTANCE,
				AccessManager.Module.INSTANCE,
				TLSecurityDeviceManager.Module.INSTANCE))));
	}

}
