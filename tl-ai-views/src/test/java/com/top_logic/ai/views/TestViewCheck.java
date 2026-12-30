/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.views;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.ai.views.ViewCheck.Finding;
import com.top_logic.base.context.TLSubSessionContext;
import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.DefaultFileManager;
import com.top_logic.basic.FileManager;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.basic.io.FileUtilities;
import com.top_logic.layout.react.control.IReactControl;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.ViewLoader;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.channel.WindowChannels;
import com.top_logic.layout.view.command.CommandCliqueService;
import com.top_logic.model.search.expr.ReadDenied;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.model.ModelService;

/**
 * The check finds what keeps a view from working - in the engine's words, at its line - and lets a
 * working view pass.
 */
public class TestViewCheck extends BasicTestCase {

	private static final String VIEW = ViewFiles.resource("test-check/page.view.xml");

	/** A view the engine reads, builds and renders passes. */
	public void testAWorkingViewPasses() {
		List<Finding> findings = ViewCheck.check(VIEW, """
			<view>
				<panel>
					<title>
						<en>Fine</en>
					</title>
				</panel>
			</view>
			""");

		assertEquals(List.of(), findings);
	}

	/** A menu, as an app bar holds one, needs the window's context menu - which a page nobody sees has too. */
	public void testAMenuRendersWithoutABrowserWindow() {
		List<Finding> findings = ViewCheck.check(VIEW, """
			<view>
				<menu>
					<text>
						<label>
							<en>More</en>
						</label>
					</text>
					<commands>
						<generic-command>
							<label>
								<en>Nothing</en>
							</label>
							<execute-script function="null"/>
						</generic-command>
					</commands>
				</menu>
			</view>
			""");

		assertEquals(List.of(), findings);
	}

	/** A property the element does not have is reported at its line by the engine's reader. */
	public void testAnUnknownPropertyIsFoundAtItsLine() {
		List<Finding> findings = ViewCheck.check(VIEW, """
			<view>
				<panel>
					<title>
						<en>Fine</en>
					</title>
					<no-such-element/>
				</panel>
			</view>
			""");

		assertEquals(findings.toString(), 1, findings.size());
		assertEquals(6, findings.get(0).line());
		assertTrue(findings.get(0).message(), findings.get(0).message().contains("no-such-element"));
	}

	/** TL-Script naming a type the model does not have fails when the view is built. */
	public void testScriptAgainstAnUnknownTypeIsFound() {
		List<Finding> findings = ViewCheck.check(VIEW, """
			<view>
				<channels>
					<channel name="selected"/>
				</channels>
				<table selection="selected" types="tl.accounts:Person">
					<columns>
						<column attribute="name"/>
					</columns>
					<rows>all(`no.such:Type`)</rows>
				</table>
			</view>
			""");

		assertFalse("The type does not exist.", findings.isEmpty());
		assertTrue(findings.toString(), findings.toString().contains("no.such"));
	}

	/** A channel nobody declared is found when the page is built. */
	public void testAnUndeclaredChannelIsFound() {
		List<Finding> findings = ViewCheck.check(VIEW, """
			<view>
				<form input="nowhere">
					<field attribute="name"/>
				</form>
			</view>
			""");

		assertEquals(findings.toString(), 1, findings.size());
		assertTrue(findings.toString(), findings.get(0).message().contains("nowhere"));
	}

	/** A command of the view embedding the checked one cannot be known, so its reference is no defect. */
	public void testAReferenceToACommandOfTheEmbeddingViewPasses() {
		List<Finding> findings = ViewCheck.check(VIEW, """
			<view>
				<panel>
					<button>
						<command-ref name="of-embedding-view"/>
					</button>
				</panel>
			</view>
			""");

		assertEquals(List.of(), findings);
	}

	/** What follows a reference to a command of the embedding view is still checked. */
	public void testAReferenceDoesNotHideOtherProblems() {
		List<Finding> findings = ViewCheck.check(VIEW, """
			<view>
				<panel>
					<button>
						<command-ref name="of-embedding-view"/>
					</button>
					<form input="nowhere"/>
				</panel>
			</view>
			""");

		assertEquals(findings.toString(), 1, findings.size());
		assertTrue(findings.toString(), findings.get(0).message().contains("nowhere"));
	}

	/** Nothing surrounds the shell of the application or a dialog, so an unknown name in it is a defect. */
	public void testAnUnknownCommandInACompleteViewIsFound() {
		for (String root : List.of("app-shell><content", "window")) {
			String end = root.contains("content") ? "content></app-shell" : root;
			List<Finding> findings = ViewCheck.check(VIEW, "<view><" + root + ">\n"
				+ "<panel><commands><generic-command name='create'><label><en>Create</en></label></generic-command>"
				+ "</commands>\n"
				+ "<button><command-ref name='craete'/></button></panel>\n"
				+ "</" + end + "></view>");

			assertEquals(findings.toString(), 1, findings.size());
			assertEquals(3, findings.get(0).line());
			assertTrue(findings.toString(), findings.get(0).message().contains("craete"));
		}
	}

	/** What a tab, a navigation item, a section or a popover shows is checked, also while it is not displayed. */
	public void testAnUnknownCommandInAUnitIsFound() {
		String content = "\n<button><command-ref name='craete'/></button>\n";
		for (String unit : List.of(
			"<tab-bar><tabs><tab id='a'>" + content + "</tab><tab id='b'/></tabs></tab-bar>",
			"<tab-bar><tabs><tab id='a'/><tab id='b'>" + content + "</tab></tabs></tab-bar>",
			"<sidebar><items><nav-item id='a'>" + content + "</nav-item><nav-item id='b'/></items></sidebar>",
			"<sidebar><items><nav-item id='a'/><nav-item id='b'>" + content + "</nav-item></items></sidebar>",
			"<accordion><sections><section id='a'>" + content + "</section></sections></accordion>",
			"<popover><trigger><button><generic-command/></button></trigger><content>" + content
				+ "</content></popover>",
			"<tab-bar><tabs><tab id='a'/><tab id='b'><tab-bar><tabs><tab id='c'/><tab id='d'>" + content
				+ "</tab></tabs></tab-bar></tab></tabs></tab-bar>")) {
			List<Finding> findings = ViewCheck.check(VIEW, complete(unit));

			assertEquals(unit + findings, 1, findings.size());
			assertEquals(unit, 2, findings.get(0).line());
			assertTrue(findings.toString(), findings.get(0).message().contains("craete"));
		}
	}

	/** A view shown by a complete one is part of it, so an unknown name is found, in the file it stands in. */
	public void testAnUnknownCommandInAReferencedViewIsFound() throws Exception {
		withViews(Map.of("page.view.xml", "<view>\n<button><command-ref name='craete'/></button></view>"), () -> {
			for (String unit : List.of("<view-ref view='page.view.xml'/>",
				"<tab-bar><tabs><tab id='a'/><tab id='b'><view-ref view='page.view.xml'/></tab></tabs></tab-bar>")) {
				List<Finding> findings = ViewCheck.check(VIEW, complete(unit));

				assertEquals(findings.toString(), 1, findings.size());
				assertEquals("page.view.xml", findings.get(0).view());
				assertEquals(2, findings.get(0).line());
				assertTrue(findings.toString(), findings.get(0).message().contains("craete"));
			}
		});
	}

	/** A view that is not there is found, and one that shows itself in a tab is built once. */
	public void testReferencesOfUnits() throws Exception {
		withViews(Map.of("page.view.xml",
			"<view><tab-bar><tabs><tab id='a'/><tab id='b'><view-ref view='page.view.xml'/></tab></tabs></tab-bar></view>"),
			() -> {
				assertEquals(List.of(), ViewCheck.check(VIEW, complete("<view-ref view='page.view.xml'/>")));

				List<Finding> findings = ViewCheck.check(VIEW, complete("<view-ref view='missing.view.xml'/>"));
				assertEquals(findings.toString(), 1, findings.size());
				assertTrue(findings.toString(), findings.get(0).message().contains("missing.view.xml"));
			});
	}

	/** A tab built only for the check sees what its page declares. */
	public void testATabOfAReferencedViewSeesItsChannels() throws Exception {
		withViews(Map.of("page.view.xml", "<view><channels><channel name='selected'/></channels>"
			+ "<tab-bar><tabs><tab id='a'/><tab id='b'><form input='selected'/></tab></tabs></tab-bar></view>"),
			() -> assertEquals(List.of(), ViewCheck.check(VIEW, complete(
				"<tab-bar><tabs><tab id='a'/><tab id='b'><view-ref view='page.view.xml'/></tab></tabs></tab-bar>"))));
	}

	/** A window channel is declared by the shell around a page, and must be there in the shell itself. */
	public void testWindowChannels() {
		String form = "<form input='window:opened'/>";
		assertEquals(List.of(), ViewCheck.check(VIEW, "<view>" + form + "</view>"));
		assertEquals(1, ViewCheck.check(VIEW, complete(form)).size());
		assertEquals(List.of(), ViewCheck.check(VIEW, "<view><app-shell><window-channels><channel name='opened'/>"
			+ "</window-channels><content>" + form + "</content></app-shell></view>"));
	}

	/** The check leaves the channels of the window alone it is asked from. */
	public void testTheOpenWindowKeepsItsChannels() {
		TLSubSessionContext window = TLContextManager.getSubSession();
		ViewChannel opened = new DefaultViewChannel("opened");
		opened.set("before");
		WindowChannels.register(window, "opened", opened);
		try {
			ViewCheck.check(VIEW, "<view><channels><derived-channel name='shown' expr=\"'checked'\"/></channels>"
				+ "<feed-channel channel='window:opened' inputs='shown'/></view>");
			assertEquals("before", opened.get());

			ViewCheck.check(VIEW, "<view><app-shell><window-channels><channel name='opened'/></window-channels>"
				+ "<content><stack/></content></app-shell></view>");
			assertSame(opened, WindowChannels.channel("opened"));
		} finally {
			WindowChannels.withdraw(window, "opened", opened);
		}
	}

	/** Any failure of a tab is found in a page checked on its own, at the line of the tab when it names none. */
	public void testAnUndeclaredChannelInATabIsFound() {
		List<Finding> findings = ViewCheck.check(VIEW,
			"<view><tab-bar><tabs><tab id='a'/>\n<tab id='b'>\n<form input='nowhere'/></tab></tabs></tab-bar></view>");

		assertEquals(findings.toString(), 1, findings.size());
		assertEquals(2, findings.get(0).line());
		assertTrue(findings.toString(), findings.get(0).message().contains("nowhere"));
	}

	/** A problem the user is told about in place of a tab is no defect of the view. */
	public void testAProblemForTheUserInATabIsNoFinding() {
		assertEquals(List.of(), ViewCheck.check(VIEW, "<view><tab-bar><tabs><tab id='a'><test-view-check-refusing/>"
			+ "</tab></tabs></tab-bar></view>"));
	}

	/** A change is not refused for a defect another view had before, but for one it causes there. */
	public void testADefectOfAnotherViewDoesNotRefuseAChange() throws Exception {
		String defective = "<view>\n<button><command-ref name='craete'/></button></view>";
		String declaring = "<view><window><panel><commands><generic-command name='craete'/></commands>"
			+ "<view-ref view='page.view.xml'/></panel></window></view>";
		withViews(Map.of("page.view.xml", defective), () -> {
			Map<String, String> before = Map.of(VIEW, complete("<view-ref view='page.view.xml'/>"));
			Map<String, String> after = Map.of(VIEW, complete("<text/><view-ref view='page.view.xml'/>"));

			assertEquals(List.of(), ViewCheck.checkChange(before, after));
			assertEquals(1, ViewCheck.checkChange(Map.of(VIEW, declaring), after).size());
			assertEquals(1, ViewCheck.checkChange(Map.of(VIEW, complete(defectiveTab())), Map.of(VIEW, complete(defectiveTab()))).size());
		});
	}

	/** Element that tells the user why it cannot be displayed. */
	public static class Refusing implements UIElement {

		/** Configuration of a {@link Refusing}. */
		@TagName("test-view-check-refusing")
		public interface Config extends UIElement.Config {

			@Override
			@ClassDefault(Refusing.class)
			Class<? extends UIElement> getImplementationClass();
		}

		/** Creates a {@link Refusing}. */
		@CalledByReflection
		public Refusing(InstantiationContext context, Config config) {
			super();
		}

		@Override
		public IReactControl createControl(ViewContext context) {
			throw ReadDenied.INSTANCE;
		}
	}

	private static String defectiveTab() {
		return "<tab-bar><tabs><tab id='a'><button><command-ref name='craete'/></button></tab></tabs></tab-bar>";
	}

	private static String complete(String content) {
		return "<view><app-shell><content>" + content + "</content></app-shell></view>";
	}

	private static void withViews(Map<String, String> views, Runnable test) throws Exception {
		File webapp = Files.createTempDirectory("tl-view-check").toFile();
		FileManager before = FileManager.getInstanceOrNull();
		FileManager.setInstance(new DefaultFileManager(webapp));
		try {
			for (Map.Entry<String, String> view : views.entrySet()) {
				Path file = new File(webapp, ViewLoader.fullPath(view.getKey()).substring(1)).toPath();
				Files.createDirectories(file.getParent());
				Files.writeString(file, view.getValue());
			}
			test.run();
		} finally {
			FileManager.setInstance(before);
			FileUtilities.deleteR(webapp);
		}
	}

	/** Text that is not XML is reported with its line before the engine is asked. */
	public void testBrokenXmlNamesItsLine() {
		List<Finding> findings = ViewCheck.check(VIEW, "<view>\n\t<panel>\n</view>\n");

		assertEquals(findings.toString(), 1, findings.size());
		assertEquals(3, findings.get(0).line());
	}

	/** Every tag a view can name can be described, with its properties. */
	public void testEveryTagIsDescribed() {
		String summary = ViewElements.summary();
		assertTrue(summary, summary.contains("table"));
		for (String line : summary.split("\n")) {
			for (String tag : line.substring(line.indexOf(':') + 1).split(",")) {
				String described = ViewElements.describe(tag.strip());
				assertNotNull(tag, described);
			}
		}
		assertTrue(ViewElements.describe("table").contains("- rows"));
	}

	/**
	 * The suite: a knowledge base with the model, so that TL-Script compiles against it.
	 */
	public static Test suite() {
		return KBSetup.getSingleKBTest(ServiceTestSetup.createSetup(new TestSuite(TestViewCheck.class),
			ModelService.Module.INSTANCE, CommandCliqueService.Module.INSTANCE));
	}
}
