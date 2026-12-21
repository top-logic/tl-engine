/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.command;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import junit.framework.Test;

import test.com.top_logic.layout.view.security.AbstractModelAccessTest;

import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.layout.provider.MetaLabelProvider;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ForwardingReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.button.CommandTrigger;
import com.top_logic.layout.react.control.overlay.ContextMenuOpener;
import com.top_logic.layout.react.control.overlay.ReactMenuControl.MenuEntry;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.ChannelRef;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.command.ActionArguments;
import com.top_logic.layout.view.command.CreateTransientAction;
import com.top_logic.layout.view.command.CreationContainer;
import com.top_logic.layout.view.command.GenericViewCommand;
import com.top_logic.layout.view.command.ViewActionChain;
import com.top_logic.layout.view.command.ViewExecutabilityRule;
import com.top_logic.layout.view.command.ViewExecutabilityRules;
import com.top_logic.model.TLObject;
import com.top_logic.model.util.TLModelPartRef;
import com.top_logic.tool.execution.ExecutableState;

/**
 * Tests the choice among the specializations of the created type in a {@link CreateTransientAction}.
 */
public class TestCreateTypeChoice extends AbstractModelAccessTest {

	private static final String CHANNEL = "container";

	private static final String DELIVERABLES = "deliverables";

	private static final String DELIVERABLE = "Deliverable";

	/** The {@link #DELIVERABLE} only {@link #ROLE_RESPONSIBLE} may create. */
	private static final String SPEC = "Spec";

	/** The {@link #DELIVERABLE} no role may create. */
	private static final String PLAN = "Plan";

	/** Concrete type with the concrete specialization {@link #SIGNED_MEMO}. */
	private static final String MEMO = "Memo";

	private static final String SIGNED_MEMO = "SignedMemo";

	private static final String TRIGGER_ID = "newButton";

	private Menu _menu;

	private ViewContext _context;

	/** The completion values of the chains: the created object, {@code null} for an aborted chain. */
	private List<Object> _results;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_menu = new Menu();
		_results = new ArrayList<>();
		ContextMenuOpener opener = new ContextMenuOpener(_menu);
		ReactContext reactContext = new ForwardingReactContext(
			new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test"))) {
			@Override
			public ContextMenuOpener getContextMenuOpener() {
				return opener;
			}
		};
		_context = new DefaultViewContext(reactContext);
		DefaultViewChannel channel = new DefaultViewChannel(CHANNEL);
		channel.set(_project);
		_context.registerChannel(CHANNEL, channel);
	}

	@Override
	protected void tearDown() throws Exception {
		_context = null;
		_results = null;
		_menu = null;
		super.tearDown();
	}

	/**
	 * A concrete type with specializations offers all of them at the triggering button, and the
	 * chain goes on with a draft of the chosen type.
	 */
	public void testChoice() {
		becomeUser(_root);
		run(action(MEMO, true, false));

		assertEquals(TRIGGER_ID, _menu._anchorId);
		assertEquals(List.of(label(MEMO), label(SIGNED_MEMO)).stream().sorted().toList(),
			_menu.labels().stream().sorted().toList());
		assertEquals("The chain waits for the choice.", List.of(), _results);

		_menu.choose(label(SIGNED_MEMO));
		assertDraft(SIGNED_MEMO);
	}

	/** Closing the menu without a choice ends the chain. */
	public void testDismiss() {
		becomeUser(_root);
		run(action(MEMO, true, false));
		_menu._closeHandler.run();

		assertEquals(1, _results.size());
		assertNull(_results.get(0));
	}

	/** Without the option, a concrete type is created without asking. */
	public void testConcreteTypeWithoutOption() {
		becomeUser(_root);
		run(action(MEMO, false, false));

		assertNull(_menu._items);
		assertDraft(MEMO);
	}

	/** With a single candidate, nothing is asked. */
	public void testSingleCandidate() {
		becomeUser(_root);
		run(action(SIGNED_MEMO, true, false));

		assertNull(_menu._items);
		assertDraft(SIGNED_MEMO);
	}

	/** An abstract type stands for its concrete specializations. */
	public void testAbstractType() {
		becomeUser(_root);
		run(action(DELIVERABLE, false, true));
		_menu.choose(label(PLAN));
		assertDraft(PLAN);
		assertSame(_project, ((TLObject) _results.get(0)).tContainer());
	}

	/** Only the types the user may create are candidates. */
	public void testFilteredByCreateRight() {
		becomeUser(_responsible);
		CreateTransientAction action = action(DELIVERABLE, true, true);
		assertSame(ExecutableState.EXECUTABLE, rule(action).isExecutable(null));
		run(action);

		assertNull("Only one type may be created.", _menu._items);
		assertDraft(SPEC);
	}

	/** The command is not offered where none of the types may be created. */
	public void testRule() {
		becomeUser(_roleless);
		assertFalse(rule(action(DELIVERABLE, true, true)).isExecutable(null).isExecutable());
		assertFalse(rule(action(MEMO, true, false)).isExecutable(null).isExecutable());

		becomeUser(_root);
		assertSame(ExecutableState.EXECUTABLE, rule(action(MEMO, true, false)).isExecutable(null));
	}

	private void assertDraft(String type) {
		assertEquals(1, _results.size());
		TLObject draft = (TLObject) _results.get(0);
		assertTrue(draft.tTransient());
		assertSame(type(type), draft.tType());
	}

	private void run(CreateTransientAction action) {
		CommandTrigger.runTriggeredBy(TRIGGER_ID,
			() -> ViewActionChain.run(_context, List.of(action), ActionArguments.NONE, _results::add));
	}

	private ViewExecutabilityRule rule(CreateTransientAction action) {
		return ViewExecutabilityRules.withIntrinsicRule(_context, new GenericViewCommand(List.of(action)),
			ViewExecutabilityRule.ALWAYS_EXECUTABLE);
	}

	private CreateTransientAction action(String type, boolean includeSpecializations, boolean inProject) {
		CreateTransientAction.Config config = TypedConfiguration.newConfigItem(CreateTransientAction.Config.class);
		set(config, CreateTransientAction.Config.TYPE, TLModelPartRef.ref(type(type)));
		set(config, CreateTransientAction.Config.INCLUDE_SPECIALIZATIONS, Boolean.valueOf(includeSpecializations));
		if (inProject) {
			set(config, CreationContainer.CONTAINER, new ChannelRef(CHANNEL));
			set(config, CreationContainer.REFERENCE, DELIVERABLES);
		}
		return new CreateTransientAction(new DefaultInstantiationContext(TestCreateTypeChoice.class), config);
	}

	private static void set(CreateTransientAction.Config config, String property, Object value) {
		config.update(config.descriptor().getProperty(property), value);
	}

	private String label(String type) {
		return MetaLabelProvider.INSTANCE.getLabel(type(type));
	}

	/**
	 * {@link ContextMenuOpener.MenuRenderer} recording the menu shown last.
	 */
	private static class Menu implements ContextMenuOpener.MenuRenderer {

		List<MenuEntry> _items;

		String _anchorId;

		Consumer<String> _selectHandler;

		Runnable _closeHandler;

		@Override
		public void show(int x, int y, List<MenuEntry> items, Consumer<String> selectHandler,
				Runnable closeHandler) {
			fail("The menu is placed at its trigger.");
		}

		@Override
		public void show(String anchorId, List<MenuEntry> items, Consumer<String> selectHandler,
				Runnable closeHandler) {
			_anchorId = anchorId;
			_items = items;
			_selectHandler = selectHandler;
			_closeHandler = closeHandler;
		}

		@Override
		public void hide() {
			// Nothing displayed.
		}

		List<String> labels() {
			return _items.stream().map(MenuEntry::label).toList();
		}

		void choose(String label) {
			MenuEntry chosen =
				_items.stream().filter(entry -> label.equals(entry.label())).findFirst().orElseThrow();
			_selectHandler.accept(chosen.id());
		}
	}

	/**
	 * The test suite, starting the services providing the labels of the offered types.
	 */
	public static Test suite() {
		return suiteWith(TestCreateTypeChoice.class, ResourcesModule.Module.INSTANCE,
			LabelProviderService.Module.INSTANCE);
	}
}
