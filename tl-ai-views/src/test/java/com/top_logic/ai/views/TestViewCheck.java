/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.views;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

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
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.basic.io.FileUtilities;
import com.top_logic.layout.responsive.DisplayClass;
import com.top_logic.layout.responsive.DisplayClassModel;
import com.top_logic.layout.react.control.IReactControl;
import com.top_logic.layout.react.control.layout.ReactStackControl;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.ViewLoader;
import com.top_logic.layout.view.channel.ChannelRef;
import com.top_logic.layout.view.channel.ChannelRefFormat;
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

	/** A view that needs a form around it. */
	private static final String FIELD = "<view><field attribute='name'/></view>";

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
			"<tab-bar><empty>" + content + "</empty><tabs><tab id='a'/></tabs></tab-bar>",
			"<sidebar><empty>" + content + "</empty><items><nav-item id='a'/></items></sidebar>",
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

	/** Both arrangements of a page are checked, whatever the width of the window the check is asked from. */
	public void testTheArrangementsForBothWidthsAreChecked() {
		String command = "\n<button><command-ref name='craete'/></button>\n";
		String channel = "\n<form input='nowhere'/>\n";
		String fine = "\n<form input='selected'/>\n";
		for (String page : List.of(
			"<display-switch><regular>%s</regular><compact><stack/></compact></display-switch>",
			"<display-switch><regular><stack/></regular><compact>%s</compact></display-switch>",
			"<display-switch><compact>%s</compact></display-switch>",
			"<display-switch><regular/><compact><display-switch><regular>%s</regular></display-switch></compact>"
				+ "</display-switch>",
			"<adaptive-detail selection='selected'><selector>%s</selector><detail><stack/></detail></adaptive-detail>",
			"<adaptive-detail selection='selected'><selector><stack/></selector><detail>%s</detail></adaptive-detail>")) {
			for (DisplayClass width : DisplayClass.values()) {
				inWindowOf(width, () -> {
					String place = width + ": " + page;
					List<Finding> findings = ViewCheck.check(VIEW, withSelection(page.formatted(command)));
					assertEquals(place + findings, 1, findings.size());
					assertEquals(place, 2, findings.get(0).line());
					assertTrue(place + findings, findings.get(0).message().contains("craete"));

					findings = ViewCheck.check(VIEW, withSelection(page.formatted(channel)));
					assertEquals(place + findings, 1, findings.size());
					assertTrue(place + findings, findings.get(0).message().contains("nowhere"));

					assertEquals(place, List.of(), ViewCheck.check(VIEW, withSelection(page.formatted(fine))));
				});
			}
		}
	}

	private static String withSelection(String content) {
		return "<view><channels><channel name='selected'/></channels><app-shell><content>" + content
			+ "</content></app-shell></view>";
	}

	/** Runs the given check in a window of the given width. */
	private static void inWindowOf(DisplayClass width, Runnable check) {
		DisplayClassModel window = DisplayClassModel.forCurrentSubSession();
		DisplayClass before = window.getDisplayClass();
		window.setDisplayClass(width);
		try {
			check.run();
		} finally {
			window.setDisplayClass(before);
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

	/** The fields of a view are checked in the form around it, however far out that is. */
	public void testAViewShownInAForm() throws Exception {
		String form = "<view><channels><channel name='edited'/></channels><form input='edited'>%s</form></view>";
		String page = "<view-ref view='test-check/page.view.xml'/>";
		String tabbed = "<tab-bar><tabs><tab id='a'/><tab id='b'>" + page + "</tab></tabs></tab-bar>";
		for (Map<String, String> around : List.of(
			Map.of("around.view.xml", form.formatted(page)),
			Map.of("around.view.xml", form.formatted(tabbed)),
			Map.of("around.view.xml", form.formatted("<view-ref view='between.view.xml'/>"), "between.view.xml",
				"<view>" + page + "</view>"),
			Map.of("around.view.xml", form.formatted(page), "other.view.xml", "<view>" + page + "</view>"),
			Map.of("around.view.xml", form.formatted("<stack/>" + page).replace("</form>", "</form>" + page)
				.replace("<form", "<stack><form").replace("</view>", "</stack></view>")))) {
			withViews(around, () -> {
				assertEquals(List.of(), ViewCheck.check(VIEW, FIELD));

				List<Finding> findings = ViewCheck.check(VIEW, "<view><stack><field attribute='name'/><tab-bar><tabs>\n"
					+ "<tab id='a'><form input='nowhere'/></tab></tabs></tab-bar></stack></view>");
				assertEquals(findings.toString(), 1, findings.size());
				assertEquals(2, findings.get(0).line());
				assertTrue(findings.toString(), findings.get(0).message().contains("nowhere"));
			});
		}
	}

	/** A field no form surrounds is found, whether the view is shown somewhere or not. */
	public void testAFieldWithoutAForm() throws Exception {
		assertMissingForm(ViewCheck.check(VIEW, FIELD));
		withViews(Map.of("around.view.xml", "<view><view-ref view='test-check/page.view.xml'/></view>",
			"naming.view.xml", "<view><!-- test-check/page.view.xml --><stack/></view>"),
			() -> assertMissingForm(ViewCheck.check(VIEW, FIELD)));
	}

	/** Taking the form away from around a view is a defect of that change. */
	public void testAChangeRemovingTheFormAroundAViewIsFound() throws Exception {
		String around = ViewLoader.fullPath("around.view.xml");
		String inForm = "<view><channels><channel name='edited'/></channels><form input='edited'>"
			+ "<view-ref view='test-check/page.view.xml'/></form></view>";
		String bare = "<view><view-ref view='test-check/page.view.xml'/></view>";
		withViews(Map.of("around.view.xml", inForm, "test-check/page.view.xml", FIELD), () -> {
			assertEquals(List.of(), ViewCheck.checkChange(Map.of(around, inForm), Map.of(around, inForm)));
			assertMissingForm(ViewCheck.checkChange(Map.of(around, inForm), Map.of(around, bare)));
			// Also when the view is changed with it.
			assertMissingForm(ViewCheck.checkChange(Map.of(around, inForm, VIEW, FIELD),
				Map.of(around, bare, VIEW, FIELD.replace("name", "email"))));
		});
		// A view and the form around it are created together.
		withViews(Map.of(), () -> assertEquals(List.of(), ViewCheck.check(Map.of(around, inForm, VIEW, FIELD))));
	}

	/** Deleting a view another one shows is found in the view of the change that still shows it. */
	public void testADeletedViewIsFoundWhereItIsShown() throws Exception {
		String around = ViewLoader.fullPath("around.view.xml");
		String text = "<view><view-ref view='test-check/page.view.xml'/></view>";
		Map<String, String> change = new HashMap<>();
		change.put(around, text);
		change.put(VIEW, null);
		withViews(Map.of("around.view.xml", text, "test-check/page.view.xml", "<view><stack/></view>"),
			() -> assertEquals(1, ViewCheck.check(change).size()));
	}

	/** The value a view gets for its channel is not missing where the view is shown. */
	public void testAViewShownWithAValue() throws Exception {
		String page = "<view><channels><channel name='shown'/>"
			+ "</channels><test-view-check-needing-value input='shown'/></view>";
		assertEquals(1, ViewCheck.check(VIEW, page).size());
		withViews(Map.of("around.view.xml", "<view><channels><derived-channel name='given' expr=\"'text'\"/></channels>"
			+ "<view-ref view='test-check/page.view.xml'><bind channel='shown' to='given'/></view-ref></view>"),
			() -> assertEquals(List.of(), ViewCheck.check(VIEW, page)));
	}

	/** The form around content that is displayed for an object only counts like any other. */
	public void testAViewShownForAnObjectOnly() throws Exception {
		String around = ViewLoader.fullPath("around.view.xml");
		for (String only : List.of(
			"<visible-if input='edited' expr='$edited != null'>%s</visible-if>",
			"<switch input='edited'><case test='$edited == null'/><default>%s</default></switch>",
			"<tab-bar><tabs><tab id='a'><access-control inputs='edited' object='$edited' operation='Read'"
				+ " type='tl.accounts:Person'/>%s</tab></tabs></tab-bar>")) {
			String shown = only.formatted("<view-ref view='test-check/page.view.xml'/>");
			String inForm = "<view><channels><channel name='edited'/></channels><form input='edited'>" + shown
				+ "</form></view>";
			String bare = "<view><channels><channel name='edited'/></channels>" + shown + "</view>";
			withViews(Map.of("around.view.xml", inForm, "test-check/page.view.xml", FIELD), () -> {
				assertEquals(only, List.of(), ViewCheck.check(VIEW, FIELD));
				assertMissingForm(ViewCheck.checkChange(Map.of(around, inForm), Map.of(around, bare)));
				// The view is not shown anymore.
				assertEquals(only, List.of(),
					ViewCheck.checkChange(Map.of(around, inForm), Map.of(around, "<view><stack/></view>")));
			});

			// What the content relies on the object for is not missing.
			String needing = "<view><channels><channel name='edited'/></channels>"
				+ only.formatted("<test-view-check-needing-value input='edited'/>") + "</view>";
			withViews(Map.of("around.view.xml", inForm), () -> {
				assertEquals(only, List.of(), ViewCheck.check(VIEW, needing));
				assertEquals(only, List.of(), ViewCheck.checkChange(Map.of(VIEW, needing), Map.of(VIEW, needing)));
				assertEquals(only, List.of(), ViewCheck.check(VIEW,
					needing.replace("</channels>", "</channels><stack><field attribute='name'/>")
						.replace("</view>", "</stack></view>")));
			});
		}
	}

	/** A view built once per object may rely on it; what is wrong with its text is found. */
	public void testAnEntryViewWithoutAnEntry() throws Exception {
		String entry = "<view><channels><channel name='shown'/></channels>"
			+ "<stack>%s<test-view-check-needing-value input='shown'/></stack></view>";
		String ref = "<view-ref view='test-check/page.view.xml'><bind channel='shown' to='row'/></view-ref>";
		String none = "all(`tl.accounts:Person`).filter(x -> false)";
		for (String list : List.of(
			"<object-list element-channel='row'><items>" + none + "</items><item>" + ref + "</item></object-list>",
			"<object-list element-channel='row'><items>" + none + "</items><item><text/></item><new-element>" + ref
				+ "</new-element></object-list>",
			"<data-grid element-channel='row' columns='[1]' column='1' items='" + none.replace("->", "-&gt;")
				+ "'><card>" + ref + "</card></data-grid>",
			"<data-list><rows>" + none + "</rows><trailing element-channel='row'>" + ref + "</trailing></data-list>",
			"<dashboard id='board'><tiles id='tiles' element-channel='row' width='\"full\"' items='" + none + "'>" + ref + "</tiles></dashboard>",
			"<wizard current-step='step'><step id='first'><text/></step><dynamic-steps element-channel='row' steps='steps'>"
				+ ref + "</dynamic-steps></wizard>",
			"<tile-stack path='step' initial='start.view.xml'><frames><frame id='entry' view='test-check/page.view.xml'><param name='shown'/>"
				+ "</frame></frames></tile-stack>")) {
			String around = "<view><channels><channel name='step'/><channel name='steps'/></channels>" + list + "</view>";
			String start = "<view><stack/></view>";
			withViews(Map.of("around.view.xml", around, "start.view.xml", start), () -> {
				assertEquals(list, List.of(), ViewCheck.check(VIEW, entry.formatted("")));
				assertFalse(list, ViewCheck.check(VIEW,
					entry.formatted("<visible-if input='shown' expr='$shown +'/>")).isEmpty());
				assertFound("no.such", ViewCheck.check(VIEW, entry.formatted(
					"<visible-if input='shown' expr='all(`no.such:Type`).size() == $shown'/>")));
				assertFound("nowhere", ViewCheck.check(VIEW, entry.formatted("<form input='nowhere'/>")));
			});
			// The list and its entry view are created or changed together.
			withViews(Map.of("start.view.xml", start), () -> assertEquals(list, List.of(), ViewCheck.check(
				Map.of(ViewLoader.fullPath("around.view.xml"), around, VIEW, entry.formatted("")))));
		}
	}

	/** An entry a list shows is checked with its value. */
	public void testAnEntryViewWithAnEntry() throws Exception {
		withViews(Map.of("around.view.xml", "<view><object-list element-channel='row'><items>['value']</items><item>"
			+ "<view-ref view='test-check/page.view.xml'><bind channel='shown' to='row'/></view-ref>"
			+ "</item></object-list></view>"), () -> {
			String entry = "<view><channels><channel name='shown'/><channel name='other'/></channels>"
				+ "<test-view-check-needing-value input='%s'/></view>";
			assertEquals(List.of(), ViewCheck.check(VIEW, entry.formatted("shown")));
			assertFound("No value", ViewCheck.check(VIEW, entry.formatted("other")));
		});
	}

	/** A view an entry view shows is shown for the entry as well, a view nobody shows is not. */
	public void testAViewWithinAnEntryView() throws Exception {
		String page = "<view><channels><channel name='shown'/></channels>"
			+ "<test-view-check-needing-value input='shown'/></view>";
		String between = "<view><channels><channel name='row'/></channels><view-ref view='test-check/page.view.xml'>"
			+ "<bind channel='shown' to='row'/></view-ref></view>";
		withViews(Map.of("between.view.xml", between), () -> assertFound("No value", ViewCheck.check(VIEW, page)));
		withViews(Map.of("between.view.xml", between, "around.view.xml", "<view><object-list element-channel='row'>"
			+ "<items>[]</items><item><view-ref view='between.view.xml'><bind channel='row' to='row'/></view-ref></item>"
			+ "</object-list></view>"), () -> assertEquals(List.of(), ViewCheck.check(VIEW, page)));
		// Naming a view does not show it.
		withViews(Map.of("around.view.xml", "<view><!-- test-check/page.view.xml --><stack/></view>"),
			() -> assertFound("No value", ViewCheck.check(VIEW, page)));
	}

	/** A dialog may rely on the value it is opened with, but nothing gives it a form. */
	public void testADialogOpenedWithAValue() throws Exception {
		String dialog = "<view><channels>%s</channels><window><title><en>Dialog</en></title>%s</window></view>";
		String shown = "<channel name='shown'/>";
		String needing = "<test-view-check-needing-value input='shown'/>";
		withViews(Map.of("around.view.xml", "<view><channels><channel name='row'/></channels><button><generic-command>"
			+ "<open-dialog dialog-view='test-check/page.view.xml'><bind channel='shown' to='row'/></open-dialog>"
			+ "</generic-command></button></view>"), () -> {
			assertEquals(List.of(), ViewCheck.check(VIEW, dialog.formatted(shown, needing)));
			assertFound("nested inside a FormElement",
				ViewCheck.check(VIEW, dialog.formatted(shown, "<field attribute='name'/>")));
			assertFound("nested inside a FormElement",
				ViewCheck.check(VIEW, dialog.formatted("", "<field attribute='name'/>")));
		});
		assertFound("No value", ViewCheck.check(VIEW, dialog.formatted(shown, needing)));
	}

	/** Taking the form away within an entry view is found, although no entry is there. */
	public void testAChangeRemovingTheFormWithinAnEntryViewIsFound() throws Exception {
		String between = ViewLoader.fullPath("between.view.xml");
		String inForm = "<view><channels><channel name='row'/></channels><form input='row'>"
			+ "<view-ref view='test-check/page.view.xml'/></form></view>";
		String bare = "<view><channels><channel name='row'/></channels><view-ref view='test-check/page.view.xml'/></view>";
		withViews(Map.of("between.view.xml", inForm, "test-check/page.view.xml", FIELD, "around.view.xml",
			"<view><object-list element-channel='row'><items>[]</items><item><view-ref view='between.view.xml'>"
				+ "<bind channel='row' to='row'/></view-ref></item></object-list></view>"),
			() -> assertMissingForm(ViewCheck.checkChange(Map.of(between, inForm), Map.of(between, bare))));
	}

	private static void assertFound(String expected, List<Finding> findings) {
		assertEquals(findings.toString(), 1, findings.size());
		assertTrue(findings.toString(), findings.get(0).message().contains(expected));
	}

	/** The view next to the checked one gives it a value, one further out the form. */
	public void testAViewGettingWhatItNeedsFromSeveralViews() throws Exception {
		String page = "<view><channels><channel name='shown'/></channels>"
			+ "<stack><test-view-check-needing-value input='shown'/><field attribute='name'/></stack></view>";
		String between = "<view><channels><derived-channel name='given' expr=\"'text'\"/></channels>"
			+ "<view-ref view='test-check/page.view.xml'><bind channel='shown' to='given'/></view-ref></view>";
		withViews(Map.of("between.view.xml", between),
			() -> assertMissingForm(ViewCheck.check(VIEW, page)));
		withViews(Map.of("between.view.xml", between, "around.view.xml", "<view><channels><channel name='edited'/>"
			+ "</channels><form input='edited'><view-ref view='between.view.xml'/></form></view>"),
			() -> assertEquals(List.of(), ViewCheck.check(VIEW, page)));
	}

	/** An annotation of a view shows a view in a form, whose object it hands on. */
	public void testAViewShownByAnAnnotation() throws Exception {
		withViews(Map.of("around.view.xml", """
			<view>
				<channels>
					<channel name="selected"/>
				</channels>
				<table selection="selected" types="tl.accounts:Person">
					<columns>
						<column attribute="name">
							<annotations>
								<attribute-view self-channel="self" view="test-check/page.view.xml"/>
							</annotations>
						</column>
					</columns>
					<rows>all(`tl.accounts:Person`)</rows>
				</table>
			</view>
			"""), () -> {
			assertEquals(List.of(), ViewCheck.check(VIEW,
				"<view><channels><channel name='self'/></channels><field attribute='name'/></view>"));
			List<Finding> findings = ViewCheck.check(VIEW, FIELD);
			assertEquals(findings.toString(), 1, findings.size());
			assertTrue(findings.toString(), findings.get(0).message().contains("self"));
		});
	}

	private static void assertMissingForm(List<Finding> findings) {
		assertEquals(findings.toString(), 1, findings.size());
		assertEquals("test-check/page.view.xml", findings.get(0).view());
		assertTrue(findings.toString(), findings.get(0).message().contains("nested inside a FormElement"));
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

	/** Element that cannot be built while its channel has no value. */
	public static class NeedingValue implements UIElement {

		/** Configuration of a {@link NeedingValue}. */
		@TagName("test-view-check-needing-value")
		public interface Config extends UIElement.Config {

			/** Configuration name for {@link #getInput()}. */
			String INPUT = "input";

			@Override
			@ClassDefault(NeedingValue.class)
			Class<? extends UIElement> getImplementationClass();

			/** The channel holding the value. */
			@Name(INPUT)
			@Format(ChannelRefFormat.class)
			ChannelRef getInput();
		}

		private final ChannelRef _input;

		/** Creates a {@link NeedingValue}. */
		@CalledByReflection
		public NeedingValue(InstantiationContext context, Config config) {
			_input = config.getInput();
		}

		@Override
		public IReactControl createControl(ViewContext context) {
			Objects.requireNonNull(context.resolveChannel(_input).get(), "No value.");
			return new ReactStackControl(context, List.of());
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
