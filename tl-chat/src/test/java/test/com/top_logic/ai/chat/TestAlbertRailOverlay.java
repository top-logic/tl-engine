/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.ai.chat;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.TLTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.ai.chat.view.ChatScopeElement;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.io.character.CharacterContent;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.module.ModuleException;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewElement;
import com.top_logic.layout.view.ViewLoader;
import com.top_logic.layout.view.element.AdaptiveDetailElement;
import com.top_logic.layout.view.element.SideRailElement;
import com.top_logic.layout.view.element.SideRailElement.SectionConfig;
import com.top_logic.layout.view.element.SplitPanelElement;
import com.top_logic.layout.view.element.SplitPanelElement.PaneConfig;
import com.top_logic.layout.view.list.DataListElement;
import com.top_logic.model.search.expr.config.ExprFormat;

/**
 * Tests that a same-path overlay of the shipped chat page {@code tl-chat/albert.view.xml} addresses
 * the sections of its {@code <side-rail>} by their name, and a list of the page by its id.
 *
 * <p>
 * The views are folded the way the application reads a view several modules provide, by
 * {@link ViewLoader#parseConfig(List)}.
 * </p>
 */
public class TestAlbertRailOverlay extends TestCase {

	/** The id of the rail beside the conversation. */
	private static final String RAIL_ID = "rail";

	/** The shipped page, read from the sources of this module. */
	private static final File ALBERT_VIEW = new File("src/main/webapp/WEB-INF/views/tl-chat/albert.view.xml");

	/** Adds a section between the shipped sections "sources" and "memories". */
	private static final String ADD_SECTION = """
			<view xmlns:config="http://www.top-logic.com/ns/config/6.0">
				<side-rail config:ref="rail">
					<section name="x" config:position="after" config:reference="sources">
						<label><en>X</en></label>
						<chat-sources/>
					</section>
				</side-rail>
			</view>
			""";

	/** Changes the shipped section "progress". */
	private static final String UPDATE_SECTION = """
			<view xmlns:config="http://www.top-logic.com/ns/config/6.0">
				<side-rail config:ref="rail">
					<section name="progress" open="false"/>
				</side-rail>
			</view>
			""";

	/** Removes the shipped section "memories". */
	private static final String REMOVE_SECTION = """
			<view xmlns:config="http://www.top-logic.com/ns/config/6.0">
				<side-rail config:ref="rail">
					<section name="memories" config:operation="remove"/>
				</side-rail>
			</view>
			""";

	/** The rows of {@link #REPLACE_MEMORY_ROWS}. */
	private static final String REPLACED_ROWS = "list()";

	/** Replaces the rows of the list of memories, addressed by its id. */
	private static final String REPLACE_MEMORY_ROWS = """
			<view xmlns:config="http://www.top-logic.com/ns/config/6.0">
				<data-list config:ref="memories">
					<rows>%s</rows>
				</data-list>
			</view>
			""".formatted(REPLACED_ROWS);

	/** The shipped page alone. */
	public void testShippedSections() throws Exception {
		SideRailElement.Config rail = rail(view());
		assertEquals(Arrays.asList("presented", "progress", "sources", "documents", "memories"), sectionNames(rail));
		assertTrue("The progress section of the shipped page starts open.", section(rail, "progress").getOpen());
		assertFalse("The sources section of the shipped page starts collapsed.", section(rail, "sources").getOpen());
		assertTrue("What the agent presents shows itself.", section(rail, "presented").getReveal());
	}

	/** A section with a new name is placed relative to a shipped section. */
	public void testAddSectionAfterSources() throws Exception {
		SideRailElement.Config rail = rail(view(ADD_SECTION));
		assertEquals(Arrays.asList("presented", "progress", "sources", "x", "documents", "memories"), sectionNames(rail));
		assertEquals("The added section keeps its content.", 1, section(rail, "x").getChildren().size());
	}

	/** A section with a shipped name updates that section and adds none. */
	public void testUpdateShippedSection() throws Exception {
		SideRailElement.Config rail = rail(view(UPDATE_SECTION));
		assertEquals(Arrays.asList("presented", "progress", "sources", "documents", "memories"), sectionNames(rail));
		SectionConfig progress = section(rail, "progress");
		assertFalse("The overlay's value replaces the shipped one.", progress.getOpen());
		assertEquals("The shipped content of the section stays.", 1, progress.getChildren().size());
		assertNotNull("The shipped icon of the section stays.", progress.getIcon());
	}

	/** A shipped section is removed by its name. */
	public void testRemoveShippedSection() throws Exception {
		SideRailElement.Config rail = rail(view(REMOVE_SECTION));
		assertEquals(Arrays.asList("presented", "progress", "sources", "documents"), sectionNames(rail));
	}

	/** An overlay replaces the rows of the list of memories; everything else of the list stays. */
	public void testReplaceRowsOfMemories() throws Exception {
		DataListElement.Config shipped = memories(view());
		DataListElement.Config changed = memories(view(REPLACE_MEMORY_ROWS));

		String replaced = ExprFormat.INSTANCE.getSpecification(changed.getRows());
		assertEquals(REPLACED_ROWS, replaced.strip());
		assertFalse("The shipped rows are others.",
			replaced.equals(ExprFormat.INSTANCE.getSpecification(shipped.getRows())));

		assertEquals(shipped.getRowChannel(), changed.getRowChannel());
		assertEquals(shipped.getObservedTypes().size(), changed.getObservedTypes().size());
		assertEquals("The shipped commands of a row stay.", 1, changed.getRowCommands().size());
	}

	/** Two sections of one name are refused, because the name is the key of the section. */
	public void testDuplicateSectionNameIsRefused() throws IOException {
		String duplicate = """
				<view xmlns:config="http://www.top-logic.com/ns/config/6.0">
					<side-rail config:ref="rail">
						<section name="x"><chat-sources/></section>
						<section name="x"><chat-sources/></section>
					</side-rail>
				</view>
				""";
		try {
			view(duplicate);
			fail("Two sections named 'x' in one rail must be refused.");
		} catch (ConfigurationException | RuntimeException ex) {
			// Expected.
		}
	}

	private static ViewElement.Config view(String... fragments) throws ConfigurationException, IOException {
		List<CharacterContent> contents = new ArrayList<>();
		contents.add(CharacterContents.newContent(
			new String(Files.readAllBytes(ALBERT_VIEW.toPath()), StandardCharsets.UTF_8), ALBERT_VIEW.getPath()));
		for (int n = 0; n < fragments.length; n++) {
			contents.add(CharacterContents.newContent(fragments[n], "test-albert-fragment-" + n + ".view.xml"));
		}
		return ViewLoader.parseConfig(contents);
	}

	private static SideRailElement.Config rail(ViewElement.Config view) {
		assertTrue("The page is one <chat>.", view.getContent() instanceof ChatScopeElement.Config);
		List<UIElement.Config> content = ((ChatScopeElement.Config) view.getContent()).getChildren();
		assertEquals("A <chat> holds one element.", 1, content.size());
		assertTrue("The <chat> holds the list and the conversation as master and detail.",
			content.get(0) instanceof AdaptiveDetailElement.Config);
		List<UIElement.Config> detail = ((AdaptiveDetailElement.Config) content.get(0)).getDetail().getChildren();
		assertEquals("The detail is one element.", 1, detail.size());
		for (PaneConfig pane : ((SplitPanelElement.Config) detail.get(0)).getPanes()) {
			for (UIElement.Config child : pane.getChildren()) {
				if (child instanceof SideRailElement.Config rail && RAIL_ID.equals(rail.getId())) {
					return rail;
				}
			}
		}
		fail("The page has no <side-rail id='" + RAIL_ID + "'> in a pane of its split panel.");
		return null;
	}

	/** The only element of the section "memories", the list of memories. */
	private static DataListElement.Config memories(ViewElement.Config view) {
		List<UIElement.Config> content = section(rail(view), "memories").getChildren();
		assertEquals("The overlay adds no second list.", 1, content.size());
		return (DataListElement.Config) content.get(0);
	}

	private static SectionConfig section(SideRailElement.Config rail, String name) {
		for (SectionConfig section : rail.getSections()) {
			if (name.equals(section.getName())) {
				return section;
			}
		}
		fail("No section '" + name + "'.");
		return null;
	}

	private static List<String> sectionNames(SideRailElement.Config rail) {
		return rail.getSections().stream().map(SectionConfig::getName).collect(Collectors.toList());
	}

	/**
	 * Test suite requiring the {@link TypeIndex} module, which resolves the element tags of a view,
	 * and the {@link ResourcesModule}.
	 */
	public static Test suite() throws ModuleException {
		return TLTestSetup.createTLTestSetup(ServiceTestSetup.createSetup(TestAlbertRailOverlay.class,
			TypeIndex.Module.INSTANCE, ResourcesModule.Module.INSTANCE));
	}

}
