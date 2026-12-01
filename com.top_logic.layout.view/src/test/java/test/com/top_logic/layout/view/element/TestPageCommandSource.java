/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.element;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.TLTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.layout.view.command.FakeCommandModelBase;

import com.top_logic.basic.AbortExecutionException;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.module.ModuleException;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.control.button.CommandModel;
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
import com.top_logic.layout.view.command.MenuRegionControl;
import com.top_logic.layout.view.command.ViewCommandSource;
import com.top_logic.layout.view.element.MenuElement;
import com.top_logic.model.listen.ModelScope;
import com.top_logic.basic.util.ResourcesModule;

/**
 * Tests for the {@code <page>} of a menu's {@code <command-sources>}: its sources are shown behind
 * one row, titled by the page or by its only source.
 */
public class TestPageCommandSource extends TestCase {

	private static final String SOURCE = "<command-source class='" + Source.class.getName() + "' name='%s'/>";

	/**
	 * The sources of a page share one page: a page of one source takes its title from the source, a
	 * page of several is titled by its label, a source outside a page stays in the first level.
	 */
	public void testTheSourcesOfAPageShareOnePage() throws Exception {
		List<MenuEntry> items = open("""
				<command-sources>
					<page>%s</page>
					<page>
						<label><en>Look</en></label>
						%s
						%s
					</page>
					%s
				</command-sources>
				""".formatted(SOURCE.formatted("Language"), SOURCE.formatted("Density"), SOURCE.formatted("Tables"),
			SOURCE.formatted("Plain")));

		assertEquals(List.of(
			"page page:0 Language=null",
			"Language-cmd @page:0",
			"page page:1 Look=null",
			"# Density @page:1",
			"Density-cmd @page:1",
			"--- @page:1",
			"# Tables @page:1",
			"Tables-cmd @page:1",
			"---",
			"# Plain",
			"Plain-cmd"), shape(items));
	}

	/**
	 * The sources come first, the groups follow them, the commands of the element close the menu,
	 * each set off by a separator.
	 */
	public void testSourcesComeBeforeGroupsBeforeCommands() throws Exception {
		List<MenuEntry> items = open("""
				<commands>
					<generic-command name="leave"><label><en>Leave</en></label></generic-command>
				</commands>
				<groups>
					<group id="account">
						<generic-command name="settings"><label><en>Settings</en></label></generic-command>
					</group>
				</groups>
				<command-sources>
					<page>%s</page>
					<page>%s</page>
					%s
				</command-sources>
				""".formatted(SOURCE.formatted("Language"), SOURCE.formatted("Theme"), SOURCE.formatted("Plain")));

		assertEquals(List.of(
			"page page:0 Language=null",
			"Language-cmd @page:0",
			"page page:1 Theme=null",
			"Theme-cmd @page:1",
			"---",
			"# Plain",
			"Plain-cmd",
			"---",
			"Settings",
			"---",
			"Leave"), shape(items));
	}

	/**
	 * A menu with {@code identity-name} opens on the head naming the account; the login name is the
	 * second line, and none where it equals the name. Without {@code identity-name} there is no head.
	 */
	public void testTheHeadNamesTheAccountOfTheChannels() throws Exception {
		String sources = "<command-sources>" + SOURCE.formatted("Plain") + "</command-sources>";

		List<MenuEntry> items = open("identity-name='name' identity-login='login'", sources,
			Map.of("name", "Giulia Ferrante", "login", "gferrante"));
		assertEquals(MenuEntry.identity("Giulia Ferrante", "gferrante"), items.get(0));
		assertEquals("---", shape(items).get(1));

		items = open("identity-name='name'", sources, Map.of("name", "root"));
		assertEquals(MenuEntry.identity("root", null), items.get(0));

		items = open("", sources, Map.of());
		assertEquals("# Plain", shape(items).get(0));
	}

	/** The row that opens a page carries the icon of the page; a page without one has none. */
	public void testTheRowOfAPageCarriesItsIcon() throws Exception {
		List<MenuEntry> items = open("""
				<command-sources>
					<page image="css:bi bi-translate">%s</page>
					<page>%s</page>
				</command-sources>
				""".formatted(SOURCE.formatted("Language"), SOURCE.formatted("Theme")));

		assertEquals("css:bi bi-translate", items.get(0).icon());
		assertNull(items.get(2).icon());
	}

	/** A page of several sources needs a title. */
	public void testAPageOfSeveralSourcesNeedsATitle() throws Exception {
		DefaultInstantiationContext context = new DefaultInstantiationContext(TestPageCommandSource.class);
		context.getInstance(page("<page>" + SOURCE.formatted("A") + SOURCE.formatted("B") + "</page>"));
		try {
			context.checkErrors();
			fail("A page of two sources without a title is a configuration error.");
		} catch (AbortExecutionException ex) {
			// Expected.
		}
	}

	/** A page does not contain another page. */
	public void testAPageInAPageIsRefused() throws Exception {
		DefaultInstantiationContext context = new DefaultInstantiationContext(TestPageCommandSource.class);
		context.getInstance(page("<page><label><en>Outer</en></label><page>" + SOURCE.formatted("A")
			+ "</page></page>"));
		try {
			context.checkErrors();
			fail("A page in a page is a configuration error.");
		} catch (AbortExecutionException ex) {
			// Expected.
		}
	}

	private static PolymorphicConfiguration<? extends ViewCommandSource> page(String xml)
			throws ConfigurationException {
		ViewElement.Config config = ViewLoader.parseConfig(List.of(CharacterContents.newContent(
			"<view><menu><text/><command-sources>" + xml + "</command-sources></menu></view>", "test-page.view.xml")));
		return ((MenuElement.Config) config.getContent()).getCommandSources().get(0);
	}

	/** The entries the menu of a {@code <menu>} with the given sources shows when opened. */
	private static List<MenuEntry> open(String sources) throws Exception {
		return open("", sources, Map.of());
	}

	/**
	 * As {@link #open(String)}, for a menu with the given attributes whose view has the given
	 * channels.
	 */
	private static List<MenuEntry> open(String attributes, String sources, Map<String, Object> channels)
			throws Exception {
		DefaultInstantiationContext instantiationContext = new DefaultInstantiationContext(TestPageCommandSource.class);
		ViewElement.Config config = ViewLoader.parseConfig(List.of(CharacterContents
			.newContent("<view><menu " + attributes + "><text/>" + sources + "</menu></view>", "test-page.view.xml")));
		UIElement element = instantiationContext.getInstance(config.getContent());
		instantiationContext.checkErrors();

		List<MenuEntry> shown = new ArrayList<>();
		MenuRenderer renderer = new MenuRenderer() {
			@Override
			public void show(int x, int y, List<MenuEntry> items, Consumer<String> selectHandler,
					Runnable closeHandler) {
				shown.addAll(items);
			}

			@Override
			public void hide() {
				// Nothing displayed.
			}
		};
		ViewContext context = new DefaultViewContext(new PageContext())
			.withContextMenuOpener(new ContextMenuOpener(renderer));
		channels.forEach((name, value) -> {
			DefaultViewChannel channel = new DefaultViewChannel(name);
			channel.set(value);
			context.registerChannel(name, channel);
		});
		MenuRegionControl region = (MenuRegionControl) element.createControl(context);
		region.attach();
		region.executeClientCommand(MenuRegionControl.CMD_OPEN_MENU, Map.of());
		return shown;
	}

	private static List<String> shape(List<MenuEntry> items) {
		List<String> result = new ArrayList<>();
		for (MenuEntry e : items) {
			String text = switch (e.type()) {
				case PAGE -> "page " + e.id() + " " + e.label() + "=" + e.value();
				case SEPARATOR -> "---";
				case HEADER -> "# " + e.label();
				case IDENTITY -> "identity " + e.label() + "=" + e.value();
				default -> e.label();
			};
			result.add(text + (e.page() == null ? "" : " @" + e.page()));
		}
		return result;
	}

	/**
	 * {@link ViewCommandSource} offering one command, labelled after its name.
	 */
	public static class Source implements ViewCommandSource {

		/**
		 * Configuration for {@link Source}.
		 */
		public interface Config extends ViewCommandSource.Config<Source> {

			/** Configuration name for {@link #getName()}. */
			String NAME = "name";

			@Override
			@ClassDefault(Source.class)
			Class<? extends Source> getImplementationClass();

			/**
			 * The name of the source, its label and the label of its command.
			 */
			@Name(NAME)
			String getName();
		}

		private final String _name;

		/**
		 * Creates a {@link Source} from configuration.
		 */
		public Source(InstantiationContext context, Config config) {
			_name = config.getName();
		}

		@Override
		public ResKey getLabel() {
			return ResKey.text(_name);
		}

		@Override
		public List<CommandModel> getCommands(ViewContext context) {
			return List.of(new FakeCommandModelBase(_name + "-cmd"));
		}
	}

	/** The context of the displayed page, see {@link TestMenuTriggerVisibility}. */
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
	 * and the resources the headings are resolved with.
	 */
	public static Test suite() throws ModuleException {
		return TLTestSetup.createTLTestSetup(ServiceTestSetup.createSetup(TestPageCommandSource.class,
			TypeIndex.Module.INSTANCE, ResourcesModule.Module.INSTANCE));
	}
}
