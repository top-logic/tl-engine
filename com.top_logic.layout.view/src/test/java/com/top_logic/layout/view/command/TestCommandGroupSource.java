/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.command;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.TLTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.module.ModuleException;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.control.overlay.ContextMenuOpener;
import com.top_logic.layout.react.control.overlay.ContextMenuOpener.MenuRenderer;
import com.top_logic.layout.react.control.overlay.ReactMenuControl.MenuEntry;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.ViewElement;
import com.top_logic.layout.view.ViewLoader;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.model.listen.ModelScope;

/**
 * Tests the {@code <command-group>} among the {@code <command-sources>} of a menu: its commands are
 * written in the view, offered at its place among the sources, and follow their input while the
 * menu is displayed.
 */
public class TestCommandGroupSource extends TestCase {

	/** The channel the commands of the test views take as input. */
	private static final String FLAG_CHANNEL = "flag";

	private ViewChannel _flag;

	private final List<MenuEntry> _shown = new ArrayList<>();

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_flag = new DefaultViewChannel(FLAG_CHANNEL);
		_shown.clear();
	}

	/**
	 * The sources of the menu come first in the order written, a command group last after the page
	 * before it, then its groups, and its commands close it - each set off by a separator.
	 */
	public void testOrder() throws Exception {
		MenuRegionControl region = menu("""
				<commands>%s</commands>
				<groups>
					<group id="g">%s</group>
				</groups>
				<command-sources>
					<command-group>%s</command-group>
					<page>
						<label><en>Look</en></label>
						<command-group>%s</command-group>
					</page>
					<command-group>
						<label><en>Last</en></label>
						%s
					</command-group>
				</command-sources>
				""".formatted(command("Own"), command("Grouped"), command("First"), command("Paged"),
			command("About")));

		assertEquals(List.of(
			"First",
			"---",
			"page page:0 Look=null",
			"Paged @page:0",
			"---",
			"# Last",
			"About",
			"---",
			"Grouped",
			"---",
			"Own"), open(region));
	}

	/**
	 * The commands of a command group follow their input while the menu is displayed, and no
	 * longer once it is taken down.
	 */
	public void testLifecycle() throws Exception {
		MenuRegionControl region = menu("""
				<command-sources>
					<command-group>
						<generic-command name="hiddenWhileEmpty" inputs="%s">
							<label><en>Hidden while empty</en></label>
							<executability>
								<null-input-hidden/>
							</executability>
						</generic-command>
					</command-group>
				</command-sources>
				""".formatted(FLAG_CHANNEL));
		assertFalse("The only entry is hidden while its input is empty.", region.offersEntry());

		_flag.set("on");
		assertTrue("The entry follows its input while the menu is displayed.", region.offersEntry());

		_flag.set(null);
		assertFalse(region.offersEntry());

		region.detach();
		_flag.set("on");
		assertFalse("A menu taken down no longer follows the input of its entries.", region.offersEntry());
	}

	/** A command group without commands contributes nothing, not even a separator. */
	public void testEmptyGroupIsLeftOut() throws Exception {
		MenuRegionControl region = menu("""
				<commands>%s</commands>
				<command-sources>
					<command-group/>
				</command-sources>
				""".formatted(command("Own")));

		assertEquals(List.of("Own"), open(region));
	}

	private static String command(String label) {
		return "<generic-command><label><en>" + label + "</en></label></generic-command>";
	}

	/** The displayed control of a {@code <menu>} with the given contents. */
	private MenuRegionControl menu(String contents) throws Exception {
		DefaultInstantiationContext instantiationContext =
			new DefaultInstantiationContext(TestCommandGroupSource.class);
		ViewElement.Config config = ViewLoader.parseConfig(List.of(CharacterContents
			.newContent("<view><menu><text/>" + contents + "</menu></view>", "test-group.view.xml")));
		UIElement element = instantiationContext.getInstance(config.getContent());
		instantiationContext.checkErrors();

		MenuRenderer renderer = new MenuRenderer() {
			@Override
			public void show(int x, int y, List<MenuEntry> items, Consumer<String> selectHandler,
					Runnable closeHandler) {
				_shown.addAll(items);
			}

			@Override
			public void hide() {
				// Nothing displayed.
			}
		};
		ViewContext context = new DefaultViewContext(new PageContext())
			.withContextMenuOpener(new ContextMenuOpener(renderer));
		context.registerChannel(FLAG_CHANNEL, _flag);

		MenuRegionControl region = (MenuRegionControl) element.createControl(context);
		// Displaying the region lets its commands follow their input.
		region.attach();
		return region;
	}

	/** The shape of the entries the given menu shows when opened. */
	private List<String> open(MenuRegionControl region) {
		_shown.clear();
		region.executeClientCommand(MenuRegionControl.CMD_OPEN_MENU, Map.of());
		List<String> result = new ArrayList<>();
		for (MenuEntry e : _shown) {
			String text = switch (e.type()) {
				case PAGE -> "page " + e.id() + " " + e.label() + "=" + e.value();
				case SEPARATOR -> "---";
				case HEADER -> "# " + e.label();
				default -> e.label();
			};
			result.add(text + (e.page() == null ? "" : " @" + e.page()));
		}
		return result;
	}

	/**
	 * The context of the displayed page.
	 *
	 * <p>
	 * Nothing displayed here is an object others observe, so the page reports no
	 * {@link ModelScope}, and the commands follow their input channel alone.
	 * </p>
	 */
	private static final class PageContext extends DefaultReactContext {

		PageContext() {
			super("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test"));
		}

		@Override
		public ModelScope getModelScope() {
			return null;
		}
	}

	/**
	 * Test suite requiring the {@link TypeIndex} module, which resolves the element tags of a view,
	 * and the resources the labels are resolved with.
	 */
	public static Test suite() throws ModuleException {
		return TLTestSetup.createTLTestSetup(ServiceTestSetup.createSetup(TestCommandGroupSource.class,
			TypeIndex.Module.INSTANCE, ResourcesModule.Module.INSTANCE));
	}
}
