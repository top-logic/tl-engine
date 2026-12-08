/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.demo;

import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import java.util.stream.Collectors;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.ModuleTestSetup;

import com.top_logic.ai.chat.view.ChatConversationElement;
import com.top_logic.ai.chat.view.PresentationPaneElement;
import com.top_logic.basic.FileManager;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.config.PropertyKind;
import com.top_logic.layout.view.ViewElement;
import com.top_logic.layout.view.ViewLoader;
import com.top_logic.layout.view.element.SideRailElement;
import com.top_logic.layout.view.element.SideRailElement.SectionConfig;
import com.top_logic.ai.core.tools.parameters.DeclaredParameters;
import com.top_logic.ai.core.tools.parameters.DeclaredParameters.InvalidArguments;

/**
 * What the chat page shows for the objects an agent <code>present</code>s (Issues #493, #616).
 *
 * <p>
 * Since #616 the {@code <presentation-pane>} in the rail renders whatever stands on its channel - one object as its form, several
 * as a table with the columns of their type, a chart - for any type. What this application decides
 * is only <em>which</em> channel: the one its conversation lets the agent write. So the test pins
 * that the two name the same channel.
 * </p>
 *
 * <p>
 * The chat page is the page tl-chat ships, folded with this demo's same-path overlay of it. The test
 * reads both the way the application does ({@link ViewLoader#loadConfig(String)}) rather than a
 * fixture, so it also fails when the configuration stops parsing or the overlay addresses an
 * element the shipped page no longer has.
 * </p>
 */
public class TestPresentedObjectsPane extends TestCase {

	/** The chat page of this demo: the page tl-chat ships and this demo's overlay of it. */
	private static final String VIEW = "/WEB-INF/views/tl-chat/albert.view.xml";

	/** What the agent presents is what the pane in the rail shows. */
	public void testThePaneShowsWhatTheAgentPresents() throws Exception {
		ViewElement.Config view = view();
		PresentationPaneElement.Config pane = search(view, PresentationPaneElement.Config.class);
		ChatConversationElement.Config conversation = search(view, ChatConversationElement.Config.class);
		assertNotNull("The chat page has a presentation pane.", pane);
		assertNotNull("The chat page has a conversation.", conversation);

		assertEquals("paneObject", pane.getInput().getChannelName());
		assertTrue("The agent may write the channel the pane shows: " + conversation.getPresent(),
			conversation.getPresent().stream().anyMatch(ref -> "paneObject".equals(ref.getChannelName())));
	}

	/** The overlay adds the demo's section after the shipped section "sources". */
	public void testTheOverlayAddsTheEventsSection() throws Exception {
		SideRailElement.Config rail = search(view(), SideRailElement.Config.class, r -> "rail".equals(r.getId()));
		assertEquals(Arrays.asList("presented", "progress", "sources", "events", "documents", "memories"),
			rail.getSections().stream().map(SectionConfig::getName).collect(Collectors.toList()));
	}

	/**
	 * The overlay adds the demo's commands to the shipped conversation, each with the parameters
	 * the agent passes.
	 */
	public void testTheOverlayAddsTheAgentCommands() throws Exception {
		ChatConversationElement.Config conversation = search(view(), ChatConversationElement.Config.class);
		Map<String, List<String>> parameters = new LinkedHashMap<>();
		for (ChatConversationElement.AgentCommand command : conversation.getAgentCommands()) {
			parameters.put(command.getName(), command.getDeclaredParameters().names());
		}
		assertEquals(Map.of(
			"createInvoice", List.of("event"),
			"openEventTab", List.of("tab", "event")), parameters);
	}

	/**
	 * The tab of {@code openEventTab} is one of the tab ids its {@code <allowed-values>} list: the
	 * model gets them as {@code enum} of the parameter's schema, and another value is refused.
	 */
	public void testTheTabIsOneOfTheAllowedValues() throws Exception {
		ChatConversationElement.Config conversation = search(view(), ChatConversationElement.Config.class);
		DeclaredParameters parameters = conversation.getAgentCommands().stream()
			.filter(command -> "openEventTab".equals(command.getName()))
			.findFirst().orElseThrow().getDeclaredParameters();

		String schema = parameters.schemaJson();
		assertTrue(schema,
			schema.contains("\"enum\":[\"overview\",\"sessions\",\"briefing\",\"registrations\",\"sponsorships\",\"invoices\"]"));

		assertEquals("sessions", parameters.bind(Map.of("tab", "sessions"), null).get("tab"));
		try {
			parameters.bind(Map.of("tab", "speakers"), null);
			fail("A tab that is not allowed is refused.");
		} catch (InvalidArguments ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains("overview, sessions, briefing, registrations, sponsorships, invoices"));
		}
	}

	/** The chat page, folded from the shipped view and this demo's overlay. */
	static ViewElement.Config view() throws Exception {
		return ViewLoader.loadConfig(VIEW);
	}

	/**
	 * The first configuration of the given type in the tree below the given one.
	 *
	 * <p>
	 * Only the properties that hold configurations are followed ({@link PropertyKind#ITEM},
	 * {@link PropertyKind#LIST}, {@link PropertyKind#ARRAY}, {@link PropertyKind#MAP}); a
	 * {@link PropertyKind#REF reference} would lead out of the tree and a
	 * {@link PropertyKind#DERIVED derived} value is computed rather than written.
	 * </p>
	 */
	static <T extends ConfigurationItem> T search(ConfigurationItem root, Class<T> type) {
		return search(root, type, item -> true);
	}

	/**
	 * The first configuration of the given type in the tree below the given one that the given test
	 * accepts, see {@link #search(ConfigurationItem, Class)}.
	 */
	private static <T extends ConfigurationItem> T search(ConfigurationItem root, Class<T> type,
			Predicate<? super T> test) {
		if (type.isInstance(root) && test.test(type.cast(root))) {
			return type.cast(root);
		}
		for (PropertyDescriptor property : root.descriptor().getProperties()) {
			switch (property.kind()) {
				case ITEM:
				case LIST:
				case ARRAY:
				case MAP: {
					T found = searchIn(root.value(property), type, test);
					if (found != null) {
						return found;
					}
					break;
				}
				default:
					break;
			}
		}
		return null;
	}

	private static <T extends ConfigurationItem> T searchIn(Object value, Class<T> type,
			Predicate<? super T> test) {
		if (value instanceof ConfigurationItem item) {
			return search(item, type, test);
		}
		if (value instanceof Collection<?> collection) {
			for (Object entry : collection) {
				T found = searchIn(entry, type, test);
				if (found != null) {
					return found;
				}
			}
		}
		if (value instanceof Map<?, ?> map) {
			for (Object entry : map.values()) {
				T found = searchIn(entry, type, test);
				if (found != null) {
					return found;
				}
			}
		}
		if (value instanceof Object[] array) {
			for (Object entry : array) {
				T found = searchIn(entry, type, test);
				if (found != null) {
					return found;
				}
			}
		}
		return null;
	}

	/**
	 * All this test needs is the {@link FileManager} over the web application and the
	 * {@code TypeIndex} that typed configuration resolves the nested element tags through.
	 */
	public static Test suite() {
		return ModuleTestSetup.setupModule(TestPresentedObjectsPane.class);
	}

}
