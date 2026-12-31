/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.react.routing;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.layout.react.dirty.ChannelVetoException;
import com.top_logic.layout.react.routing.RouteChangeListener;
import com.top_logic.layout.react.routing.RouteManager;
import com.top_logic.layout.react.routing.RouteMatch;
import com.top_logic.layout.react.routing.RoutePattern;
import com.top_logic.layout.react.routing.RouteSegment;
import com.top_logic.layout.react.routing.RoutingParticipant;

/**
 * Tests for {@link RouteManager}.
 */
public class TestRouteManager extends TestCase {

	static class MockParticipant implements RoutingParticipant {

		private final List<RoutePattern> _routes;

		RouteSegment _activeSegment;

		ResKey _label;

		boolean _titlesContent = true;

		private RouteMatch _lastActivation;

		private final List<RouteChangeListener> _listeners = new ArrayList<>();

		MockParticipant(List<RoutePattern> routes) {
			_routes = routes;
		}

		@Override
		public List<RoutePattern> declaredRoutes() {
			return _routes;
		}

		@Override
		public void activateRoute(RouteMatch match) {
			_lastActivation = match;
			_activeSegment = new RouteSegment(
				match.pattern().produce(match.params()));
		}

		@Override
		public RouteSegment activeRouteSegment() {
			return _activeSegment;
		}

		@Override
		public ResKey activeRouteLabel() {
			return _label;
		}

		@Override
		public boolean titlesContent() {
			return _titlesContent;
		}

		/**
		 * Renames what the active segment names and reports the change.
		 */
		void rename(String label) {
			_label = label == null ? null : ResKey.text(label);
			notifyRouteChange(_activeSegment != null ? _activeSegment : new RouteSegment(""));
		}

		@Override
		public void addRouteChangeListener(RouteChangeListener l) {
			_listeners.add(l);
		}

		@Override
		public void removeRouteChangeListener(RouteChangeListener l) {
			_listeners.remove(l);
		}

		void simulateNavigation(String itemId, Map<String, String> params) {
			RoutePattern pattern = _routes.stream()
				.filter(r -> r.itemId().equals(itemId)).findFirst().orElseThrow();
			_activeSegment = new RouteSegment(pattern.produce(params));
			notifyRouteChange(_activeSegment);
		}

		void notifyRouteChange(RouteSegment segment) {
			for (RouteChangeListener l : new ArrayList<>(_listeners)) {
				l.onRouteChange(this, segment);
			}
		}

		RouteMatch lastActivation() {
			return _lastActivation;
		}
	}

	/**
	 * A {@link MockParticipant} that has a state without a route to return to.
	 */
	static class ResettableParticipant extends MockParticipant {

		private boolean _reset;

		ResettableParticipant(List<RoutePattern> routes) {
			super(routes);
		}

		@Override
		public void resetRoute() {
			_reset = true;
			_activeSegment = null;
		}

		boolean wasReset() {
			return _reset;
		}
	}

	/**
	 * Tests that the composed URL reflects the active segment of a single participant.
	 */
	public void testUrlComposition() {
		RouteManager rm = new RouteManager();
		MockParticipant sidebar = new MockParticipant(List.of(
			RoutePattern.compile("/explore", "explore"),
			RoutePattern.compile("/listings", "listings")));
		rm.register(sidebar);
		sidebar.simulateNavigation("explore", Map.of());
		assertEquals("explore", rm.currentUrl());
	}

	/**
	 * Tests that a URL is resolved by a participant registering while the display is built for it.
	 */
	public void testPendingUrlResolution() {
		RouteManager rm = new RouteManager();
		rm.adoptUrl("explore");
		MockParticipant sidebar = new MockParticipant(List.of(
			RoutePattern.compile("/explore", "explore"),
			RoutePattern.compile("/listings", "listings")));
		rm.register(sidebar);
		assertNull("The URL is read once the display is built.", sidebar.lastActivation());

		rm.resolvePending();
		assertNotNull(sidebar.lastActivation());
		assertEquals("explore", sidebar.lastActivation().itemId());
	}

	/**
	 * Tests that path parameters are extracted during pending URL resolution.
	 */
	public void testParamResolution() {
		RouteManager rm = new RouteManager();
		rm.adoptUrl("property/42");
		MockParticipant sidebar = new MockParticipant(List.of(
			RoutePattern.compile("/property/:id", "detail")));
		rm.register(sidebar);
		assertNull("The URL is read once the display is built.", sidebar.lastActivation());

		rm.resolvePending();
		assertNotNull(sidebar.lastActivation());
		assertEquals("42", sidebar.lastActivation().params().get("id"));
	}

	/**
	 * Tests that multiple participants compose a nested URL.
	 */
	public void testNestedComposition() {
		RouteManager rm = new RouteManager();
		MockParticipant sidebar = new MockParticipant(List.of(
			RoutePattern.compile("/explore", "explore")));
		MockParticipant tabs = new MockParticipant(List.of(
			RoutePattern.compile("/featured", "featured"),
			RoutePattern.compile("/nearby", "nearby")));
		rm.register(sidebar);
		sidebar.simulateNavigation("explore", Map.of());
		rm.register(tabs);
		tabs.simulateNavigation("featured", Map.of());
		assertEquals("explore/featured", rm.currentUrl());
	}

	/**
	 * Tests that URL change notifications are delivered to the handler.
	 */
	public void testUrlChangeNotification() {
		RouteManager rm = new RouteManager();
		List<String> urlChanges = new ArrayList<>();
		rm.setUrlChangeHandler((url, title, replace) -> urlChanges.add(url));

		MockParticipant sidebar = new MockParticipant(List.of(
			RoutePattern.compile("/explore", "explore")));
		rm.register(sidebar);
		sidebar.simulateNavigation("explore", Map.of());
		assertEquals(1, urlChanges.size());
		assertEquals("explore", urlChanges.get(0));
	}

	/**
	 * Tests that {@code navigateToRoute} activates the matching route on a registered participant.
	 */
	public void testNavigateToRoute() {
		RouteManager rm = new RouteManager();
		MockParticipant sidebar = new MockParticipant(List.of(
			RoutePattern.compile("/explore", "explore"),
			RoutePattern.compile("/listings", "listings")));
		rm.register(sidebar);
		sidebar.simulateNavigation("explore", Map.of());

		rm.navigateToRoute("listings");
		assertEquals("listings", sidebar.lastActivation().itemId());
	}

	/**
	 * Tests that unregistering a participant removes its segment from the composed URL.
	 */
	public void testUnregister() {
		RouteManager rm = new RouteManager();
		MockParticipant sidebar = new MockParticipant(List.of(
			RoutePattern.compile("/explore", "explore")));
		rm.register(sidebar);
		rm.unregister(sidebar);
		assertEquals("", rm.currentUrl());
	}

	/**
	 * Tests that the URL is composed from the displayed participants, not from the sequence in which
	 * the participants registered.
	 */
	public void testCompositionFollowsDisplay() {
		RouteManager rm = new RouteManager();
		MockParticipant tabs = new MockParticipant(List.of(
			RoutePattern.compile("/featured", "featured")));
		MockParticipant sidebar = new MockParticipant(List.of(
			RoutePattern.compile("/explore", "explore")));

		// A tab rendered lazily registers after the sidebar it is displayed in.
		rm.register(tabs);
		tabs.simulateNavigation("featured", Map.of());
		rm.register(sidebar);
		sidebar.simulateNavigation("explore", Map.of());

		rm.setDisplayedParticipants(() -> List.of(sidebar, tabs));
		assertEquals("explore/featured", rm.currentUrl());
	}

	/**
	 * Tests that a registered participant the display does not contain is passed over when a pending
	 * URL is resolved, and that a participant the display shows only after an earlier activation
	 * takes its turn: the frames of a tile stack each carry a tab bar declaring the same routes, and
	 * the segment following the stack's route belongs to the tab bar of the frame that route puts on
	 * top, not to the one of a frame it covers.
	 */
	public void testPendingUrlIsResolvedByDisplayedParticipantsOnly() {
		RouteManager rm = new RouteManager();
		List<RoutePattern> tabRoutes = List.of(
			RoutePattern.compile("/contact", "contact"),
			RoutePattern.compile("/accounts", "accounts"));
		MockParticipant lowerTabs = new MockParticipant(tabRoutes);
		MockParticipant upperTabs = new MockParticipant(tabRoutes);
		List<MockParticipant> displayed = new ArrayList<>();
		MockParticipant stack = new MockParticipant(List.of(
			RoutePattern.compile("/person/:person", "person"))) {
			@Override
			public void activateRoute(RouteMatch match) {
				super.activateRoute(match);
				// The route puts the upper frame on top, which uncovers nothing and covers the lower one.
				displayed.clear();
				displayed.addAll(List.of(this, upperTabs));
			}
		};
		// Registration order: the stack, then the tab bars frame by frame - the tab bar of the covered
		// frame registered before the one of the frame on top.
		rm.register(stack);
		rm.register(lowerTabs);
		rm.register(upperTabs);
		displayed.addAll(List.of(stack, lowerTabs));
		rm.setDisplayedParticipants(() -> new ArrayList<>(displayed));

		rm.adoptUrl("person/1/accounts");
		rm.resolvePending();
		rm.finishAdoption();

		assertNotNull(stack.lastActivation());
		assertNull("Tab bar of a covered frame must not take up the route.", lowerTabs.lastActivation());
		assertNotNull("Tab bar of the frame on top takes up the route.", upperTabs.lastActivation());
		assertEquals("accounts", upperTabs.lastActivation().pattern().itemId());
		assertEquals("person/1/accounts", rm.currentUrl());
	}

	/**
	 * Tests that a participant that has left the display contributes no segment, even while it is
	 * still registered.
	 */
	public void testUndisplayedParticipantIsNotComposed() {
		RouteManager rm = new RouteManager();
		MockParticipant sidebar = new MockParticipant(List.of(
			RoutePattern.compile("/explore", "explore")));
		MockParticipant tabs = new MockParticipant(List.of(
			RoutePattern.compile("/featured", "featured")));
		rm.register(sidebar);
		sidebar.simulateNavigation("explore", Map.of());
		rm.register(tabs);
		tabs.simulateNavigation("featured", Map.of());

		rm.setDisplayedParticipants(() -> List.of(sidebar));
		assertEquals("explore", rm.currentUrl());
	}

	/**
	 * Tests that adopting a URL the browser already displays creates no history entry, neither while
	 * the URL is resolved nor for the display the resolution materializes afterwards.
	 */
	public void testNavigationCreatesNoHistoryEntry() {
		RouteManager rm = new RouteManager();
		List<Boolean> replaceFlags = new ArrayList<>();
		MockParticipant sidebar = new MockParticipant(List.of(
			RoutePattern.compile("/explore", "explore"),
			RoutePattern.compile("/listings", "listings")));
		rm.register(sidebar);
		sidebar.simulateNavigation("explore", Map.of());

		rm.setUrlChangeHandler((url, title, replace) -> replaceFlags.add(replace));
		rm.navigateToRoute("listings");
		assertEquals("listings", rm.currentUrl());

		// The navigated-to view materializes its display only when it is rendered, so a tab of it
		// enters the composition after the navigation has been resolved.
		MockParticipant tabs = new MockParticipant(List.of(
			RoutePattern.compile("/featured", "featured")));
		tabs.simulateNavigation("featured", Map.of());
		rm.register(tabs);

		assertEquals("listings/featured", rm.currentUrl());
		assertFalse("A browser navigation must not push a history entry.", replaceFlags.contains(Boolean.FALSE));
	}

	/**
	 * Tests that a pending URL is adopted by a display that already exists, i.e. whose participants
	 * are registered before the URL to adopt is known.
	 */
	public void testPendingUrlAdoptedByExistingDisplay() {
		RouteManager rm = new RouteManager();
		MockParticipant sidebar = new MockParticipant(List.of(
			RoutePattern.compile("/explore", "explore"),
			RoutePattern.compile("/listings", "listings")));
		rm.register(sidebar);
		sidebar.simulateNavigation("explore", Map.of());

		rm.adoptUrl("listings");
		rm.resolvePending();

		assertEquals("listings", sidebar.lastActivation().itemId());
		assertEquals("listings", rm.currentUrl());
	}

	/**
	 * Tests that a URL the display cannot reproduce is corrected without a history entry, and only
	 * once the adoption is through with the segments it can resolve.
	 */
	public void testUnresolvableUrlIsCorrected() {
		RouteManager rm = new RouteManager();
		List<String> urls = new ArrayList<>();
		List<Boolean> replaceFlags = new ArrayList<>();
		MockParticipant sidebar = new MockParticipant(List.of(
			RoutePattern.compile("/explore", "explore")));
		rm.register(sidebar);
		sidebar.simulateNavigation("explore", Map.of());

		rm.setUrlChangeHandler((url, title, replace) -> {
			urls.add(url);
			replaceFlags.add(replace);
		});
		rm.adoptUrl("nowhere");
		rm.resolvePending();
		assertEquals("Nothing is reported while the display may still materialize.", List.of(), urls);

		rm.finishAdoption();

		assertEquals(List.of("explore"), urls);
		assertEquals(List.of(Boolean.TRUE), replaceFlags);
	}

	/**
	 * Tests that a display change carried out as a navigation reports one history entry, however many
	 * participants appear and disappear while it is applied.
	 */
	public void testNavigationReportsOneHistoryEntry() {
		RouteManager rm = new RouteManager();
		List<String> urls = new ArrayList<>();
		List<Boolean> replaceFlags = new ArrayList<>();
		MockParticipant sidebar = new MockParticipant(List.of(
			RoutePattern.compile("/explore", "explore"),
			RoutePattern.compile("/listings", "listings")));
		MockParticipant leavingTab = new MockParticipant(List.of(
			RoutePattern.compile("/featured", "featured")));
		rm.register(sidebar);
		sidebar.simulateNavigation("explore", Map.of());
		leavingTab.simulateNavigation("featured", Map.of());
		rm.register(leavingTab);

		rm.setUrlChangeHandler((url, title, replace) -> {
			urls.add(url);
			replaceFlags.add(replace);
		});

		MockParticipant enteringTab = new MockParticipant(List.of(
			RoutePattern.compile("/nearby", "nearby")));
		rm.navigate(() -> {
			// What the item left behind displayed goes away, what the selected one displays appears.
			rm.unregister(leavingTab);
			enteringTab.simulateNavigation("nearby", Map.of());
			rm.register(enteringTab);
			sidebar.simulateNavigation("listings", Map.of());
		});

		assertEquals("listings/nearby", rm.currentUrl());
		assertEquals(List.of("listings/nearby"), urls);
		assertEquals(List.of(Boolean.FALSE), replaceFlags);
	}

	/**
	 * Tests that a navigation carried out in several steps, each changing a route, reports one history
	 * entry with the URL the display arrives at.
	 */
	public void testNavigationOverStepsReportsOneHistoryEntry() {
		RouteManager rm = new RouteManager();
		List<String> urls = new ArrayList<>();
		List<Boolean> replaceFlags = new ArrayList<>();
		MockParticipant sidebar = new MockParticipant(List.of(
			RoutePattern.compile("/explore", "explore"),
			RoutePattern.compile("/people", "people")));
		MockParticipant selection = new MockParticipant(List.of(
			RoutePattern.compile("/:id", "id")));
		rm.register(sidebar);
		sidebar.simulateNavigation("explore", Map.of());
		rm.register(selection);

		rm.setUrlChangeHandler((url, title, replace) -> {
			urls.add(url);
			replaceFlags.add(replace);
		});

		RouteManager.Navigation navigation = rm.beginNavigation();
		sidebar.simulateNavigation("people", Map.of());
		selection.simulateNavigation("id", Map.of("id", "2240"));
		assertEquals("Nothing is reported while the navigation is open.", List.of(), urls);
		navigation.end();

		assertEquals(List.of("people/2240"), urls);
		assertEquals(List.of(Boolean.FALSE), replaceFlags);
	}

	/**
	 * Tests that navigations begun within another one report nothing when they end, and the
	 * outermost one reports what all of them changed.
	 */
	public void testNestedNavigationsReportOnce() {
		RouteManager rm = new RouteManager();
		List<String> urls = new ArrayList<>();
		List<Boolean> replaceFlags = new ArrayList<>();
		MockParticipant sidebar = new MockParticipant(List.of(
			RoutePattern.compile("/explore", "explore"),
			RoutePattern.compile("/people", "people")));
		MockParticipant tabs = new MockParticipant(List.of(
			RoutePattern.compile("/contact", "contact")));
		rm.register(sidebar);
		sidebar.simulateNavigation("explore", Map.of());

		rm.setUrlChangeHandler((url, title, replace) -> {
			urls.add(url);
			replaceFlags.add(replace);
		});

		RouteManager.Navigation outer = rm.beginNavigation();
		rm.navigate(() -> sidebar.simulateNavigation("people", Map.of()));
		RouteManager.Navigation inner = rm.beginNavigation();
		tabs.simulateNavigation("contact", Map.of());
		rm.register(tabs);
		inner.end();
		assertEquals("An inner navigation reports nothing.", List.of(), urls);
		outer.end();

		assertEquals(List.of("people/contact"), urls);
		assertEquals(List.of(Boolean.FALSE), replaceFlags);
	}

	/**
	 * Tests that a page beginning a passage while the display settles has its address reported, as a
	 * replacement: a sidebar opens an item by itself, whose page leads the user through a state without
	 * an address.
	 */
	public void testPassageBegunWhileSettling() {
		RouteManager rm = new RouteManager();
		List<String> urls = new ArrayList<>();
		List<Boolean> replaceFlags = new ArrayList<>();
		MockParticipant sidebar = new MockParticipant(List.of(
			RoutePattern.compile("/wizard", "wizard"),
			RoutePattern.compile("/people", "people")));
		MockParticipant steps = new MockParticipant(List.of(
			RoutePattern.compile("/waiting", "waiting"),
			RoutePattern.compile("/result", "result")));
		rm.register(sidebar);
		rm.setUrlChangeHandler((url, title, replace) -> {
			urls.add(url);
			replaceFlags.add(replace);
		});

		List<RouteManager.Passage> passages = new ArrayList<>();
		rm.settle(() -> {
			sidebar.simulateNavigation("wizard", Map.of());
			steps.simulateNavigation("waiting", Map.of());
			rm.register(steps);
			RouteManager.Passage passage =
				rm.beginPassage(participant -> participant == steps ? new RouteSegment("result") : null);
			passage.announce();
			passages.add(passage);
		});
		assertEquals(List.of("wizard/result"), urls);
		assertEquals(List.of(Boolean.TRUE), replaceFlags);

		steps.simulateNavigation("result", Map.of());
		passages.get(0).endReplacing();
		assertEquals("The address stays.", List.of("wizard/result"), urls);

		rm.navigate(() -> {
			rm.unregister(steps);
			sidebar.simulateNavigation("people", Map.of());
		});
		assertEquals(List.of("wizard/result", "people"), urls);
		assertEquals("The user navigated.", List.of(Boolean.TRUE, Boolean.FALSE), replaceFlags);
	}

	/**
	 * Tests that a navigation arriving where the display started reports nothing.
	 */
	public void testNavigationWithoutChangeReportsNothing() {
		RouteManager rm = new RouteManager();
		List<String> urls = new ArrayList<>();
		MockParticipant sidebar = new MockParticipant(List.of(
			RoutePattern.compile("/explore", "explore"),
			RoutePattern.compile("/people", "people")));
		rm.register(sidebar);
		sidebar.simulateNavigation("explore", Map.of());
		rm.setUrlChangeHandler((url, title, replace) -> urls.add(url));
		rm.adoptUrl("explore");
		rm.finishAdoption();

		RouteManager.Navigation navigation = rm.beginNavigation();
		sidebar.simulateNavigation("people", Map.of());
		sidebar.simulateNavigation("explore", Map.of());
		navigation.end();

		assertEquals(List.of(), urls);
	}

	/**
	 * Tests that ending a navigation a second time neither reports again nor ends a navigation
	 * around it.
	 */
	public void testEndingNavigationTwiceReportsOnce() {
		RouteManager rm = new RouteManager();
		List<String> urls = new ArrayList<>();
		MockParticipant sidebar = new MockParticipant(List.of(
			RoutePattern.compile("/explore", "explore"),
			RoutePattern.compile("/people", "people"),
			RoutePattern.compile("/projects", "projects")));
		rm.register(sidebar);
		sidebar.simulateNavigation("explore", Map.of());
		rm.setUrlChangeHandler((url, title, replace) -> urls.add(url));

		RouteManager.Navigation outer = rm.beginNavigation();
		RouteManager.Navigation inner = rm.beginNavigation();
		sidebar.simulateNavigation("people", Map.of());
		inner.end();
		inner.end();
		assertEquals("The outer navigation is still open.", List.of(), urls);

		outer.end();
		assertEquals(List.of("people"), urls);

		sidebar.simulateNavigation("projects", Map.of());
		outer.end();
		assertEquals("A change after the navigation is a navigation of its own.",
			List.of("people", "projects"), urls);
	}

	/**
	 * Tests that a navigation ended by a failing display change reports what the change got to
	 * apply, and leaves later changes reported.
	 */
	public void testFailingNavigationReportsWhatItApplied() {
		RouteManager rm = new RouteManager();
		List<String> urls = new ArrayList<>();
		MockParticipant sidebar = new MockParticipant(List.of(
			RoutePattern.compile("/explore", "explore"),
			RoutePattern.compile("/people", "people")));
		rm.register(sidebar);
		sidebar.simulateNavigation("explore", Map.of());
		rm.setUrlChangeHandler((url, title, replace) -> urls.add(url));

		try {
			rm.navigate(() -> {
				sidebar.simulateNavigation("people", Map.of());
				throw new IllegalStateException("Expected failure.");
			});
			fail("The failure must reach the caller.");
		} catch (IllegalStateException ex) {
			// Expected.
		}
		assertEquals(List.of("people"), urls);

		sidebar.simulateNavigation("explore", Map.of());
		assertEquals(List.of("people", "explore"), urls);
	}

	/**
	 * Tests that a URL adopted while a navigation is open is reported as a replacement once the
	 * adoption finishes, and that what the navigation changes afterwards becomes a history entry when
	 * it ends.
	 */
	public void testAdoptionWhileNavigationIsOpen() {
		RouteManager rm = new RouteManager();
		List<String> urls = new ArrayList<>();
		List<Boolean> replaceFlags = new ArrayList<>();
		MockParticipant sidebar = new MockParticipant(List.of(
			RoutePattern.compile("/explore", "explore"),
			RoutePattern.compile("/people", "people")));
		MockParticipant tabs = new MockParticipant(List.of(
			RoutePattern.compile("/contact", "contact")));
		rm.register(sidebar);
		sidebar.simulateNavigation("explore", Map.of());
		rm.setUrlChangeHandler((url, title, replace) -> {
			urls.add(url);
			replaceFlags.add(replace);
		});

		RouteManager.Navigation navigation = rm.beginNavigation();
		sidebar.simulateNavigation("people", Map.of());

		// The user moves back in the browser history while the navigation waits.
		rm.navigateToRoute("explore");
		assertEquals("Nothing is reported while the adoption runs.", List.of(), urls);
		rm.finishAdoption();
		assertEquals("explore", rm.currentUrl());
		assertEquals("The adopted URL is what the display composes, so nothing is corrected.",
			List.of(), urls);

		// The navigation goes on after the adoption.
		tabs.simulateNavigation("contact", Map.of());
		rm.register(tabs);
		assertEquals("The navigation is still open.", List.of(), urls);
		navigation.end();

		assertEquals(List.of("explore/contact"), urls);
		assertEquals(List.of(Boolean.FALSE), replaceFlags);
	}

	/**
	 * Tests that the adoption of a URL while a navigation is open reports the display it arrives at,
	 * including what the navigation changed up to then, as a replacement.
	 */
	public void testAdoptionWhileNavigationIsOpenCorrectsAddressBar() {
		RouteManager rm = new RouteManager();
		List<String> urls = new ArrayList<>();
		List<Boolean> replaceFlags = new ArrayList<>();
		MockParticipant sidebar = new MockParticipant(List.of(
			RoutePattern.compile("/explore", "explore")));
		MockParticipant tabs = new MockParticipant(List.of(
			RoutePattern.compile("/contact", "contact")));
		rm.register(sidebar);
		sidebar.simulateNavigation("explore", Map.of());
		rm.setUrlChangeHandler((url, title, replace) -> {
			urls.add(url);
			replaceFlags.add(replace);
		});

		RouteManager.Navigation navigation = rm.beginNavigation();
		tabs.simulateNavigation("contact", Map.of());
		rm.register(tabs);

		rm.navigateToRoute("explore");
		rm.finishAdoption();
		assertEquals(List.of("explore/contact"), urls);
		assertEquals(List.of(Boolean.TRUE), replaceFlags);

		navigation.end();
		assertEquals("Ending the navigation reports nothing that the adoption reported.",
			List.of("explore/contact"), urls);
	}

	/**
	 * Tests that a freshly loaded page is told the URL its display composes, even though an earlier
	 * page of the same window was already shown that URL.
	 */
	public void testFreshPageIsToldTheComposedUrl() {
		RouteManager rm = new RouteManager();
		List<String> urls = new ArrayList<>();
		MockParticipant sidebar = new MockParticipant(List.of(
			RoutePattern.compile("/explore", "explore")));
		rm.register(sidebar);
		sidebar.simulateNavigation("explore", Map.of());

		rm.setUrlChangeHandler((url, title, replace) -> urls.add(url));

		// The page displays no route at all, whatever the page before it displayed.
		rm.adoptUrl("");
		rm.resolvePending();
		rm.finishAdoption();

		assertEquals(List.of("explore"), urls);
	}

	/**
	 * Tests that a value the display establishes for a segment the adopted URL left unspecified
	 * reaches the address bar without a history entry.
	 */
	public void testDefaultValueOfAdoptedUrlCreatesNoHistoryEntry() {
		RouteManager rm = new RouteManager();
		List<String> urls = new ArrayList<>();
		List<Boolean> replaceFlags = new ArrayList<>();
		MockParticipant sidebar = new MockParticipant(List.of(
			RoutePattern.compile("/listings", "listings")));
		MockParticipant selection = new MockParticipant(List.of(
			RoutePattern.compile("/:id", "id")));
		rm.register(sidebar);

		rm.setUrlChangeHandler((url, title, replace) -> {
			urls.add(url);
			replaceFlags.add(replace);
		});

		// The URL names the view but not the object within it.
		rm.adoptUrl("listings");
		rm.resolvePending();

		// Rendering the view registers its route parameter and selects a default.
		rm.register(selection);
		selection.simulateNavigation("id", Map.of("id", "42"));
		rm.finishAdoption();

		assertEquals("listings/42", rm.currentUrl());
		assertFalse("The default of an adopted URL must not push a history entry.",
			replaceFlags.contains(Boolean.FALSE));
		assertEquals("listings/42", urls.get(urls.size() - 1));
	}

	/**
	 * Tests that a route change reported by a displayed participant pushes a history entry, so that
	 * the user can undo the navigation with the back button.
	 */
	public void testUserNavigationCreatesHistoryEntry() {
		RouteManager rm = new RouteManager();
		List<Boolean> replaceFlags = new ArrayList<>();
		MockParticipant sidebar = new MockParticipant(List.of(
			RoutePattern.compile("/explore", "explore"),
			RoutePattern.compile("/listings", "listings")));
		rm.register(sidebar);
		sidebar.simulateNavigation("explore", Map.of());

		rm.setUrlChangeHandler((url, title, replace) -> replaceFlags.add(replace));
		sidebar.simulateNavigation("listings", Map.of());

		assertEquals(List.of(Boolean.FALSE), replaceFlags);
	}

	/**
	 * Tests that a display change applied while a URL is adopted reports nothing: it is the display
	 * settling into the URL the client already shows, not a navigation away from it, and the end of
	 * the adoption reports what the display composes then - here the URL the client shows already.
	 */
	public void testDisplayChangeWhileAdoptingIsNoHistoryEntry() {
		RouteManager rm = new RouteManager();
		List<Boolean> replaceFlags = new ArrayList<>();
		MockParticipant sidebar = new MockParticipant(List.of(
			RoutePattern.compile("/explore", "explore"),
			RoutePattern.compile("/listings", "listings")));
		rm.register(sidebar);
		sidebar.simulateNavigation("explore", Map.of());

		rm.setUrlChangeHandler((url, title, replace) -> replaceFlags.add(replace));
		rm.adoptUrl("listings");
		rm.navigate(() -> sidebar.simulateNavigation("listings", Map.of()));
		rm.finishAdoption();

		assertEquals("listings", rm.currentUrl());
		assertEquals("The display materializing into the adopted URL reports nothing of its own.",
			List.of(), replaceFlags);
	}

	/**
	 * Tests that a URL naming fewer segments than the display shows returns the participant which
	 * displayed the segment it leaves out to its state without a route.
	 */
	public void testShorterUrlResetsUnnamedParticipant() {
		RouteManager rm = new RouteManager();
		MockParticipant sidebar = new MockParticipant(List.of(
			RoutePattern.compile("/a", "a")));
		ResettableParticipant detail = new ResettableParticipant(List.of(
			RoutePattern.compile("/detail/:id", "id")));
		rm.register(sidebar);
		sidebar.simulateNavigation("a", Map.of());
		rm.register(detail);
		detail.simulateNavigation("id", Map.of("id", "x"));
		assertEquals("a/detail/x", rm.currentUrl());

		// The way back out of the detail.
		rm.navigateToRoute("a");
		rm.finishAdoption();

		assertTrue("What the URL leaves out is what the user navigated away from.", detail.wasReset());
		assertEquals("a", rm.currentUrl());
	}

	/**
	 * Tests that a URL naming a segment for a participant of the display activates it instead of
	 * resetting it.
	 */
	public void testNamedParticipantIsActivatedNotReset() {
		RouteManager rm = new RouteManager();
		MockParticipant sidebar = new MockParticipant(List.of(
			RoutePattern.compile("/a", "a")));
		ResettableParticipant detail = new ResettableParticipant(List.of(
			RoutePattern.compile("/detail/:id", "id")));
		rm.register(sidebar);
		sidebar.simulateNavigation("a", Map.of());
		rm.register(detail);

		rm.adoptUrl("a/detail/x");
		rm.resolvePending();
		rm.finishAdoption();

		assertFalse("A participant the URL names is not reset.", detail.wasReset());
		assertEquals("x", detail.lastActivation().params().get("id"));
		assertEquals("a/detail/x", rm.currentUrl());
	}

	/**
	 * Tests that a back navigation is reported only with the URL the display settles on - and not at
	 * all where that is the URL the browser already shows.
	 */
	public void testBackNavigationReportsTheSettledUrlOnly() {
		RouteManager rm = new RouteManager();
		MockParticipant sidebar = new MockParticipant(List.of(
			RoutePattern.compile("/a", "a")));
		ResettableParticipant detail = new ResettableParticipant(List.of(
			RoutePattern.compile("/detail/:id", "id")));
		rm.register(sidebar);
		sidebar.simulateNavigation("a", Map.of());
		rm.register(detail);
		detail.simulateNavigation("id", Map.of("id", "x"));

		List<String> urls = new ArrayList<>();
		rm.setUrlChangeHandler((url, title, replace) -> urls.add(url));

		// The way back out of the detail, which the display reaches by resetting what the URL leaves
		// out - a state the address bar describes before the display arrives at it.
		rm.navigateToRoute("a");
		rm.finishAdoption();

		assertEquals("a", rm.currentUrl());
		assertEquals("Nothing is reported halfway through the adoption, and the URL it settles on is "
			+ "the one the browser already shows.", List.of(), urls);
	}

	/**
	 * Tests that a refused URL leaves the display as it is and is not reported - its caller tells the
	 * client which address it is left with.
	 */
	public void testCancelledAdoptionLeavesDisplay() {
		RouteManager rm = new RouteManager();
		MockParticipant sidebar = new MockParticipant(List.of(
			RoutePattern.compile("/a", "a"),
			RoutePattern.compile("/b", "b")));
		ResettableParticipant detail = new ResettableParticipant(List.of(
			RoutePattern.compile("/detail/:id", "id")));
		rm.register(sidebar);
		sidebar.simulateNavigation("a", Map.of());
		rm.register(detail);
		detail.simulateNavigation("id", Map.of("id", "x"));

		List<String> urls = new ArrayList<>();
		rm.setUrlChangeHandler((url, title, replace) -> urls.add(url));

		// A form with unsaved input vetoes leaving it.
		rm.adoptUrl("b");
		rm.cancelAdoption();

		assertEquals("What the refusal keeps is what the display shows.", "a/detail/x", rm.currentUrl());
		assertFalse("A URL that is not taken up resets nothing.", detail.wasReset());
		assertEquals("The refusal is reported by its caller, together with the address it restores.",
			List.of(), urls);
	}

	/**
	 * Tests that a navigation after a refused URL is a history entry again, rather than a replacement
	 * of the address the refusal restored.
	 */
	public void testNavigationAfterCancelIsHistoryEntry() {
		RouteManager rm = new RouteManager();
		List<Boolean> replaceFlags = new ArrayList<>();
		MockParticipant sidebar = new MockParticipant(List.of(
			RoutePattern.compile("/a", "a"),
			RoutePattern.compile("/b", "b")));
		rm.register(sidebar);
		sidebar.simulateNavigation("a", Map.of());

		rm.adoptUrl("b");
		rm.cancelAdoption();

		rm.setUrlChangeHandler((url, title, replace) -> replaceFlags.add(replace));
		sidebar.simulateNavigation("b", Map.of());

		assertEquals("b", rm.currentUrl());
		assertEquals(List.of(Boolean.FALSE), replaceFlags);
	}

	/**
	 * Tests that a refused URL without an answer to carry the kept address reports that address as a
	 * replacement of the refused one, and never the refused URL itself.
	 */
	public void testRefusedAdoptionReportsKeptUrl() {
		RouteManager rm = new RouteManager();
		MockParticipant sidebar = new MockParticipant(List.of(
			RoutePattern.compile("/a", "a"),
			RoutePattern.compile("/b", "b")));
		ResettableParticipant detail = new ResettableParticipant(List.of(
			RoutePattern.compile("/detail/:id", "id")));
		rm.register(sidebar);
		sidebar.simulateNavigation("a", Map.of());
		rm.register(detail);
		detail.simulateNavigation("id", Map.of("id", "x"));

		List<String> urls = new ArrayList<>();
		List<Boolean> replaceFlags = new ArrayList<>();
		rm.setUrlChangeHandler((url, title, replace) -> {
			urls.add(url);
			replaceFlags.add(replace);
		});

		// A page loaded for "b" into the existing display, which a form with unsaved input refuses.
		rm.adoptUrl("b");
		rm.refuseAdoption();

		assertEquals("What the refusal keeps is what the display shows.", "a/detail/x", rm.currentUrl());
		assertFalse("A URL that is not taken up resets nothing.", detail.wasReset());
		assertEquals("The kept URL is reported, the refused one is not.", List.of("a/detail/x"), urls);
		assertEquals("The kept URL replaces the refused one in the address bar.", List.of(Boolean.TRUE),
			replaceFlags);
		assertFalse(rm.isAdopting());
	}

	/**
	 * Tests that a navigation after a refused URL that was reported by the {@link RouteManager} is a
	 * history entry again.
	 */
	public void testNavigationAfterRefusalIsHistoryEntry() {
		RouteManager rm = new RouteManager();
		List<String> urls = new ArrayList<>();
		List<Boolean> replaceFlags = new ArrayList<>();
		MockParticipant sidebar = new MockParticipant(List.of(
			RoutePattern.compile("/a", "a"),
			RoutePattern.compile("/b", "b")));
		rm.register(sidebar);
		sidebar.simulateNavigation("a", Map.of());

		rm.adoptUrl("b");
		rm.refuseAdoption();

		rm.setUrlChangeHandler((url, title, replace) -> {
			urls.add(url);
			replaceFlags.add(replace);
		});
		// The user now reaches the refused page from inside the display.
		sidebar.simulateNavigation("b", Map.of());

		assertEquals(List.of("b"), urls);
		assertEquals(List.of(Boolean.FALSE), replaceFlags);
	}

	/**
	 * Tests that a display re-attached for a page loaded into it, which holds unsaved input, does not
	 * refuse the URL while it attaches, but when {@link RouteManager#resolvePending()} reads it, and
	 * takes up nothing more of the URL then.
	 */
	public void testVetoOfReattachedDisplayIsReportedByResolvePending() {
		RouteManager rm = new RouteManager();
		VetoingParticipant sidebar = new VetoingParticipant(List.of(
			RoutePattern.compile("/a", "a"),
			RoutePattern.compile("/b", "b")));
		MockParticipant other = new MockParticipant(List.of(
			RoutePattern.compile("/b", "b")));
		rm.register(sidebar);
		sidebar.simulateNavigation("a", Map.of());
		rm.register(other);
		// The page is unloaded, which detaches the display.
		rm.unregister(sidebar);
		rm.unregister(other);

		List<String> urls = new ArrayList<>();
		List<Boolean> replaceFlags = new ArrayList<>();
		rm.setUrlChangeHandler((url, title, replace) -> {
			urls.add(url);
			replaceFlags.add(replace);
		});

		// A page loaded for "b" re-attaches the display, whose sidebar holds unsaved input.
		rm.adoptUrl("b");
		sidebar._veto = true;
		rm.register(sidebar);
		rm.register(other);

		assertNull("Nothing is asked while the display attaches.", sidebar._thrown);
		try {
			rm.resolvePending();
			fail("The refusal must be reported.");
		} catch (ChannelVetoException ex) {
			assertSame(sidebar._thrown, ex);
		}
		assertNull("Nothing more of a refused URL is taken up.", other.lastActivation());

		rm.refuseAdoption();
		assertEquals("a", rm.currentUrl());
		assertEquals(List.of("a"), urls);
		assertEquals(List.of(Boolean.TRUE), replaceFlags);
	}

	/**
	 * Tests that a failure of a re-attached display to take up the URL is reported by
	 * {@link RouteManager#resolvePending()}, not by attaching the display.
	 */
	public void testFailureOfReattachedDisplayIsReportedByResolvePending() {
		RouteManager rm = new RouteManager();
		VetoingParticipant sidebar = new VetoingParticipant(List.of(
			RoutePattern.compile("/a", "a"),
			RoutePattern.compile("/b", "b")));
		rm.register(sidebar);
		sidebar.simulateNavigation("a", Map.of());
		rm.unregister(sidebar);

		List<String> urls = new ArrayList<>();
		List<Boolean> replaceFlags = new ArrayList<>();
		rm.setUrlChangeHandler((url, title, replace) -> {
			urls.add(url);
			replaceFlags.add(replace);
		});

		rm.adoptUrl("b");
		sidebar._failure = new IllegalStateException("Cannot show b.");
		rm.register(sidebar);

		try {
			rm.resolvePending();
			fail("The failure must be reported.");
		} catch (IllegalStateException ex) {
			assertSame(sidebar._failure, ex);
		}

		rm.refuseAdoption();
		assertEquals("a", rm.currentUrl());
		assertEquals(List.of("a"), urls);
		assertEquals(List.of(Boolean.TRUE), replaceFlags);
	}

	/**
	 * Tests that a re-attached display holding no unsaved input takes up the URL.
	 */
	public void testReattachedDisplayWithoutVetoResolves() {
		RouteManager rm = new RouteManager();
		VetoingParticipant sidebar = new VetoingParticipant(List.of(
			RoutePattern.compile("/a", "a"),
			RoutePattern.compile("/b", "b")));
		rm.register(sidebar);
		sidebar.simulateNavigation("a", Map.of());
		rm.unregister(sidebar);

		List<String> urls = new ArrayList<>();
		rm.setUrlChangeHandler((url, title, replace) -> urls.add(url));

		rm.adoptUrl("b");
		rm.register(sidebar);
		rm.resolvePending();
		rm.finishAdoption();

		assertEquals("b", rm.currentUrl());
		assertEquals("The client shows the adopted URL already.", List.of(), urls);
	}

	/**
	 * Tests that a participant that enters the display with the activation of another one and refuses
	 * the URL ends the resolution with its refusal.
	 */
	public void testVetoOfParticipantBroughtInIsThrown() {
		RouteManager rm = new RouteManager();
		VetoingParticipant detail = new VetoingParticipant(List.of(
			RoutePattern.compile("/detail", "detail")));
		detail._veto = true;
		MountingParticipant sidebar = new MountingParticipant(List.of(
			RoutePattern.compile("/m", "m")), rm, detail);
		rm.register(sidebar);

		try {
			rm.navigateToRoute("m/detail");
			fail("The refusal must be reported.");
		} catch (ChannelVetoException ex) {
			assertSame(detail._thrown, ex);
		}
	}

	/**
	 * Tests that a participant an activation of the URL brought into the display keeps the segment it
	 * establishes itself, even though the URL named none for it.
	 */
	public void testParticipantMountedByActivationIsNotReset() {
		RouteManager rm = new RouteManager();
		ResettableParticipant selection = new ResettableParticipant(List.of(
			RoutePattern.compile("/:id", "id")));
		// Activating the sidebar item materializes the view it names, which registers its selection.
		MountingParticipant sidebar = new MountingParticipant(List.of(
			RoutePattern.compile("/a", "a")), rm, selection);
		rm.register(sidebar);

		// The URL names the view but not the object within it.
		rm.adoptUrl("a");
		rm.resolvePending();

		// The view that appeared picks a default of its own.
		selection.simulateNavigation("id", Map.of("id", "42"));
		rm.finishAdoption();

		assertFalse("What an activation of the URL brought into the display is part of what it asked for.",
			selection.wasReset());
		assertEquals("a/42", rm.currentUrl());
	}

	/**
	 * Tests that a display re-registering while a URL is adopted - a page loaded into the control
	 * tree its window still holds, which attaches that tree - is reset where the URL does not name
	 * what it shows.
	 */
	public void testReRegisteredDisplayIsResetByShorterUrl() {
		RouteManager rm = new RouteManager();
		MockParticipant sidebar = new MockParticipant(List.of(
			RoutePattern.compile("/a", "a")));
		ResettableParticipant detail = new ResettableParticipant(List.of(
			RoutePattern.compile("/detail/:id", "id")));
		rm.register(sidebar);
		sidebar.simulateNavigation("a", Map.of());
		rm.register(detail);
		detail.simulateNavigation("id", Map.of("id", "x"));
		assertEquals("a/detail/x", rm.currentUrl());

		// The bare URL entered in the address bar: it is adopted before the tree the window holds is
		// attached again, so every participant of that tree registers while the adoption is running.
		rm.adoptUrl("a");
		rm.unregister(sidebar);
		rm.unregister(detail);
		rm.register(sidebar);
		rm.register(detail);
		rm.resolvePending();
		rm.finishAdoption();

		assertTrue("Re-registering is not being brought into the display by the URL.",
			detail.wasReset());
		assertEquals("a", rm.currentUrl());
	}

	/**
	 * Tests that a display built for a URL - its participants register for the first time while the
	 * URL is adopted - keeps the segments it establishes itself where the URL names none, while the
	 * same display adopting a shorter URL later on is reset.
	 */
	public void testDisplayBuiltForUrlIsNotReset() {
		RouteManager rm = new RouteManager();
		ResettableParticipant detail = new ResettableParticipant(List.of(
			RoutePattern.compile("/detail/:id", "id")));

		// A window loading its page for the first time: the URL is adopted before the display is
		// built, whose view selects a default.
		rm.adoptUrl("");
		rm.register(detail);
		detail.simulateNavigation("id", Map.of("id", "x"));
		rm.resolvePending();
		rm.finishAdoption();

		assertFalse("A display built for the URL establishes what the URL leaves open.", detail.wasReset());
		assertEquals("detail/x", rm.currentUrl());

		// The back button, returning to the address without the detail.
		rm.navigateToRoute("");
		rm.finishAdoption();
		assertTrue("A display that exists already is reset to what the URL names.", detail.wasReset());
		assertEquals("", rm.currentUrl());
	}

	/**
	 * Tests that a participant which always displays something keeps its segment where the URL names
	 * none, because it has no state without a route to return to.
	 */
	public void testParticipantWithoutResetKeepsSegment() {
		RouteManager rm = new RouteManager();
		MockParticipant sidebar = new MockParticipant(List.of(
			RoutePattern.compile("/a", "a")));
		MockParticipant tabs = new MockParticipant(List.of(
			RoutePattern.compile("/featured", "featured")));
		rm.register(sidebar);
		sidebar.simulateNavigation("a", Map.of());
		rm.register(tabs);
		tabs.simulateNavigation("featured", Map.of());

		rm.navigateToRoute("a");
		rm.finishAdoption();

		assertEquals("A tab bar shows one of its tabs whatever the URL says.", "a/featured",
			rm.currentUrl());
	}

	/**
	 * Tests that a participant displaying a chain of routes is offered the rest of the URL again
	 * after each route it takes up, while one displaying a single thing is offered one route.
	 */
	public void testSequenceOfRoutesReachesOneParticipant() {
		RouteManager rm = new RouteManager();
		SequenceParticipant path = new SequenceParticipant(List.of(
			RoutePattern.compile("/person/:person", "person"),
			RoutePattern.compile("/order/:order", "order")));
		rm.register(path);

		rm.adoptUrl("person/1/order/7");
		rm.resolvePending();

		assertEquals("A drill-down path takes up one route per frame.",
			List.of("person=1", "order=7"), path.activations());

		MockParticipant single = new MockParticipant(List.of(
			RoutePattern.compile("/:id", "id")));
		RouteManager other = new RouteManager();
		other.register(single);
		other.adoptUrl("1/7");
		other.resolvePending();

		assertEquals("A participant displaying one thing takes up one route.", "1",
			single.lastActivation().params().get("id"));
	}

	/**
	 * Tests that the query parameters of the displayed participants form the query string of the
	 * composed URL, behind its path.
	 */
	public void testQueryComposition() {
		RouteManager rm = new RouteManager();
		MockParticipant sidebar = new MockParticipant(List.of(
			RoutePattern.compile("/listings", "listings")));
		QueryParticipant filter = new QueryParticipant("q");
		QueryParticipant sort = new QueryParticipant("sort");
		rm.register(sidebar);
		sidebar.simulateNavigation("listings", Map.of());
		rm.register(filter);
		rm.register(sort);

		assertEquals("A participant with nothing to say contributes no parameter.", "listings",
			rm.currentUrl());

		filter.setValue("a b");
		sort.setValue("name");
		assertEquals("listings?q=a+b&sort=name", rm.currentUrl());

		filter.setValue(null);
		assertEquals("listings?sort=name", rm.currentUrl());
	}

	/**
	 * Tests that the query of an adopted URL is offered to the participants, decoded, without
	 * changing how its path is resolved.
	 */
	public void testAdoptedQueryReachesParticipants() {
		RouteManager rm = new RouteManager();
		MockParticipant sidebar = new MockParticipant(List.of(
			RoutePattern.compile("/a/:id", "detail")));
		QueryParticipant filter = new QueryParticipant("q");
		rm.register(sidebar);
		rm.register(filter);

		rm.adoptUrl("a/b?q=x%20y");
		rm.resolvePending();
		rm.finishAdoption();

		assertEquals("The query is no part of the path.", "b", sidebar.lastActivation().params().get("id"));
		assertEquals(Map.of("q", "x y"), filter.activatedQuery());
		assertEquals("a/b?q=x+y", rm.currentUrl());
	}

	/**
	 * Tests that a participant appearing while a URL is adopted is offered the query of that URL,
	 * because a parameter belongs to whichever participant declares it, wherever in the display that
	 * is.
	 */
	public void testAdoptedQueryReachesLateParticipant() {
		RouteManager rm = new RouteManager();
		MockParticipant sidebar = new MockParticipant(List.of(
			RoutePattern.compile("/a", "a")));
		rm.register(sidebar);

		rm.adoptUrl("a?q=late");
		rm.resolvePending();

		// The view the URL named materializes and brings its filter into the display.
		QueryParticipant filter = new QueryParticipant("q");
		rm.register(filter);
		rm.finishAdoption();

		assertEquals(Map.of("q", "late"), filter.activatedQuery());
		assertEquals("a?q=late", rm.currentUrl());
	}

	/**
	 * Tests that a URL without the parameter says nothing about the value: what the view establishes
	 * stands, and the address bar is completed with it as a replacement.
	 */
	public void testUrlWithoutParameterKeepsValue() {
		RouteManager rm = new RouteManager();
		MockParticipant sidebar = new MockParticipant(List.of(
			RoutePattern.compile("/a", "a")));
		QueryParticipant filter = new QueryParticipant("q");
		rm.register(sidebar);
		rm.register(filter);
		filter.setValue("established");

		List<Boolean> replaceFlags = new ArrayList<>();
		rm.setUrlChangeHandler((url, title, replace) -> replaceFlags.add(replace));

		rm.adoptUrl("a");
		rm.resolvePending();
		rm.finishAdoption();

		assertNull("A URL without the parameter activates nothing.", filter.activatedQuery());
		assertEquals("a?q=established", rm.currentUrl());
		assertEquals(List.of(Boolean.TRUE), replaceFlags);
	}

	/**
	 * Tests that the participants are told which parameters the URL carries once it is taken up, also
	 * for a URL without a query, and not for a URL the display refused.
	 */
	public void testParametersNotNamedAreReset() {
		RouteManager rm = new RouteManager();
		QueryParticipant filter = new QueryParticipant("q");
		rm.register(filter);

		rm.adoptUrl("?q=first");
		rm.resolvePending();
		assertNull("Only once the URL is taken up.", filter.resetQuery());
		rm.finishAdoption();
		assertEquals(Map.of("q", "first"), filter.resetQuery());

		rm.navigateToRoute("");
		rm.cancelAdoption();
		assertEquals("A refused URL resets nothing.", Map.of("q", "first"), filter.resetQuery());

		List<String> reported = new ArrayList<>();
		rm.setUrlChangeHandler((url, title, replace) -> reported.add(url));
		rm.navigateToRoute("");
		rm.finishAdoption();
		assertEquals(Map.of(), filter.resetQuery());
		assertEquals("Reported once, if at all.", 1, reported.size());

		rm.navigateToRoute("");
		filter.clearOnReset();
		reported.clear();
		rm.finishAdoption();
		assertEquals("", rm.currentUrl());
		assertEquals("The client shows this URL already.", List.of(), reported);
	}

	/**
	 * Tests that a change of the query alone is no history entry, although the participant reported it
	 * as a navigation: refining what the page shows stays on that page.
	 */
	public void testQueryChangeIsNoHistoryEntry() {
		RouteManager rm = new RouteManager();
		MockParticipant sidebar = new MockParticipant(List.of(
			RoutePattern.compile("/a", "a"),
			RoutePattern.compile("/b", "b")));
		QueryParticipant filter = new QueryParticipant("q");
		rm.register(sidebar);
		sidebar.simulateNavigation("a", Map.of());
		rm.register(filter);

		List<String> urls = new ArrayList<>();
		List<Boolean> replaceFlags = new ArrayList<>();
		rm.setUrlChangeHandler((url, title, replace) -> {
			urls.add(url);
			replaceFlags.add(replace);
		});

		filter.setValue("x");
		filter.setValue("xy");
		assertEquals(List.of("a?q=x", "a?q=xy"), urls);
		assertEquals("A filter the user narrows is not a page to come back from.",
			List.of(Boolean.TRUE, Boolean.TRUE), replaceFlags);

		// A change of the path is a navigation, whatever the query does.
		sidebar.simulateNavigation("b", Map.of());
		assertEquals("b?q=xy", urls.get(urls.size() - 1));
		assertEquals(Boolean.FALSE, replaceFlags.get(replaceFlags.size() - 1));
	}

	/**
	 * Tests that the display being built up for an adopted URL reports nothing while it exchanges what
	 * it contains, and that the URL it arrives at is reported once.
	 */
	public void testDisplayRebuildWhileAdoptingReportsOnce() {
		RouteManager rm = new RouteManager();
		MockParticipant leaving = new MockParticipant(List.of(
			RoutePattern.compile("/a", "a")));
		MockParticipant entering = new MockParticipant(List.of(
			RoutePattern.compile("/b", "b")));
		rm.register(leaving);
		leaving.simulateNavigation("a", Map.of());

		List<String> urls = new ArrayList<>();
		List<Boolean> replaceFlags = new ArrayList<>();
		rm.setUrlChangeHandler((url, title, replace) -> {
			urls.add(url);
			replaceFlags.add(replace);
		});

		// The page the client shows is loaded into the control tree the window still holds: attaching
		// that tree unregisters what leaves the display and registers what enters it, and neither is
		// an address of its own.
		rm.adoptUrl("b");
		rm.unregister(leaving);
		entering.simulateNavigation("b", Map.of());
		rm.register(entering);
		assertEquals("Nothing is reported while the display is being built up.", List.of(), urls);

		rm.finishAdoption();

		assertEquals("b", rm.currentUrl());
		assertEquals("The URL the display arrives at is the one the client already shows.", List.of(),
			urls);
	}

	/**
	 * Tests that the one URL an adoption reports is the one the display arrives at, where that differs
	 * from the URL the client shows.
	 */
	public void testCorrectedUrlOfRebuiltDisplayIsReportedOnce() {
		RouteManager rm = new RouteManager();
		MockParticipant sidebar = new MockParticipant(List.of(
			RoutePattern.compile("/a", "a")));
		MockParticipant tabs = new MockParticipant(List.of(
			RoutePattern.compile("/featured", "featured")));
		rm.register(sidebar);
		sidebar.simulateNavigation("a", Map.of());

		List<String> urls = new ArrayList<>();
		List<Boolean> replaceFlags = new ArrayList<>();
		rm.setUrlChangeHandler((url, title, replace) -> {
			urls.add(url);
			replaceFlags.add(replace);
		});

		// A URL naming only the view, whose display then re-registers a tab of its own.
		rm.adoptUrl("a");
		rm.unregister(tabs);
		tabs.simulateNavigation("featured", Map.of());
		rm.register(tabs);
		rm.resolvePending();
		rm.finishAdoption();

		assertEquals(List.of("a/featured"), urls);
		assertEquals(List.of(Boolean.TRUE), replaceFlags);
	}

	/**
	 * Tests that a held URL is the one the manager carries, whatever the display shows.
	 */
	public void testHeldUrlIsCurrentUrl() {
		RouteManager rm = new RouteManager();
		MockParticipant sidebar = new MockParticipant(List.of(
			RoutePattern.compile("/explore", "explore")));
		rm.register(sidebar);
		sidebar.simulateNavigation("explore", Map.of());

		rm.holdUrl("my-refunds?year=2026");

		assertEquals("my-refunds?year=2026", rm.currentUrl());
	}

	/**
	 * Tests that the display the hold covers corrects nothing in the address bar, not even when it is
	 * complete.
	 */
	public void testHeldUrlSurvivesFinishedDisplay() {
		RouteManager rm = new RouteManager();
		ResettableParticipant sidebar = new ResettableParticipant(List.of(
			RoutePattern.compile("/explore", "explore")));
		rm.register(sidebar);
		sidebar.simulateNavigation("explore", Map.of());

		List<String> urls = new ArrayList<>();
		rm.setUrlChangeHandler((url, title, replace) -> urls.add(url));

		rm.holdUrl("my-refunds");
		rm.resolvePending();
		rm.finishAdoption();

		assertEquals("Nothing is reported for a display that is not the application.", List.of(), urls);
		assertFalse("What the held display shows is none of the URL's business.", sidebar.wasReset());
		assertEquals("my-refunds", rm.currentUrl());
	}

	/**
	 * Tests that a participant appearing while a URL is held is neither activated nor reset, and
	 * composes nothing.
	 */
	public void testParticipantRegisteringWhileHeld() {
		RouteManager rm = new RouteManager();
		rm.holdUrl("explore");

		List<String> urls = new ArrayList<>();
		rm.setUrlChangeHandler((url, title, replace) -> urls.add(url));

		ResettableParticipant sidebar = new ResettableParticipant(List.of(
			RoutePattern.compile("/explore", "explore")));
		rm.register(sidebar);
		sidebar.simulateNavigation("explore", Map.of());
		rm.finishAdoption();

		assertNull("The held URL names a page of the application, which this display is not.",
			sidebar.lastActivation());
		assertFalse(sidebar.wasReset());
		assertEquals(List.of(), urls);
		assertEquals("explore", rm.currentUrl());
	}

	/**
	 * Tests that a URL the client navigates to while the hold lasts is held in turn.
	 */
	public void testNavigateToRouteWhileHeld() {
		RouteManager rm = new RouteManager();
		MockParticipant sidebar = new MockParticipant(List.of(
			RoutePattern.compile("/explore", "explore")));
		rm.register(sidebar);
		rm.holdUrl("my-refunds");

		List<String> urls = new ArrayList<>();
		rm.setUrlChangeHandler((url, title, replace) -> urls.add(url));

		rm.navigateToRoute("explore");

		assertEquals("explore", rm.currentUrl());
		assertNull(sidebar.lastActivation());
		assertEquals(List.of(), urls);
	}

	/**
	 * Tests that adopting a URL ends the hold, so the display that is the application takes its URL up
	 * as it does without one.
	 */
	public void testAdoptAfterHold() {
		RouteManager rm = new RouteManager();
		rm.holdUrl("explore");

		List<String> urls = new ArrayList<>();
		rm.setUrlChangeHandler((url, title, replace) -> urls.add(url));

		rm.adoptUrl("explore");
		MockParticipant sidebar = new MockParticipant(List.of(
			RoutePattern.compile("/explore", "explore"),
			RoutePattern.compile("/listings", "listings")));
		rm.register(sidebar);
		rm.finishAdoption();

		assertEquals("explore", sidebar.lastActivation().itemId());
		assertEquals("explore", rm.currentUrl());
		assertEquals("The display arrives at the URL the client already shows.", List.of(), urls);

		sidebar.simulateNavigation("listings", Map.of());
		assertEquals(List.of("listings"), urls);
	}

	/** A URL delivered to the client, with the title and the history mode it was delivered with. */
	private record Delivery(String url, String title, boolean replace) {
		// Pure data.
	}

	private static MockParticipant labelled(String label, RoutePattern... routes) {
		MockParticipant result = new MockParticipant(List.of(routes));
		result._label = label == null ? null : ResKey.text(label);
		return result;
	}

	/**
	 * Tests that the page is titled after the innermost labelled participant, followed by the
	 * application title.
	 */
	public void testTitleNamesInnermostLabel() {
		RouteManager rm = new RouteManager();
		rm.setApplicationTitle(ResKey.text("Demo"));
		List<Delivery> deliveries = new ArrayList<>();
		rm.setUrlChangeHandler((url, title, replace) -> deliveries.add(new Delivery(url, title, replace)));

		MockParticipant sidebar = labelled("Explore", RoutePattern.compile("/explore", "explore"));
		MockParticipant tabs = labelled("Featured", RoutePattern.compile("/featured", "featured"));
		rm.register(sidebar);
		sidebar.simulateNavigation("explore", Map.of());
		assertEquals("Explore – Demo", deliveries.get(deliveries.size() - 1).title());

		rm.register(tabs);
		tabs.simulateNavigation("featured", Map.of());
		assertEquals("Featured – Demo", rm.currentTitle());
		Delivery last = deliveries.get(deliveries.size() - 1);
		assertEquals("explore/featured", last.url());
		assertEquals("The title does not travel with the URL it belongs to.", "Featured – Demo",
			last.title());
	}

	/**
	 * Tests that a participant without a label leaves the title to the labelled participant around
	 * it.
	 */
	public void testUnlabelledParticipantKeepsOuterLabel() {
		RouteManager rm = new RouteManager();
		rm.setApplicationTitle(ResKey.text("Demo"));
		MockParticipant sidebar = labelled("Explore", RoutePattern.compile("/explore", "explore"));
		MockParticipant filter = labelled(null, RoutePattern.compile("/featured", "featured"));
		rm.register(sidebar);
		sidebar.simulateNavigation("explore", Map.of());
		rm.register(filter);
		filter.simulateNavigation("featured", Map.of());
		assertEquals("Explore – Demo", rm.currentTitle());
	}

	/**
	 * Tests that a display naming no label is titled with the application title alone, and one
	 * without an application title with the label alone.
	 */
	public void testTitleWithoutLabelOrApplicationTitle() {
		RouteManager rm = new RouteManager();
		MockParticipant sidebar = labelled(null, RoutePattern.compile("/explore", "explore"));
		rm.register(sidebar);
		sidebar.simulateNavigation("explore", Map.of());
		assertEquals("Neither a label nor an application title gives no title.", "", rm.currentTitle());

		rm.setApplicationTitle(ResKey.text("Demo"));
		assertEquals("Demo", rm.currentTitle());

		rm.setApplicationTitle(null);
		sidebar._label = ResKey.text("Explore");
		assertEquals("Explore", rm.currentTitle());
	}

	/**
	 * Tests that renaming what the display shows delivers the title with the unchanged URL as a
	 * replacement, and that a report changing neither delivers nothing.
	 */
	public void testTitleOnlyChange() {
		RouteManager rm = new RouteManager();
		rm.setApplicationTitle(ResKey.text("Demo"));
		List<Delivery> deliveries = new ArrayList<>();
		rm.setUrlChangeHandler((url, title, replace) -> deliveries.add(new Delivery(url, title, replace)));
		MockParticipant sidebar = labelled("Ticket 4711", RoutePattern.compile("/ticket", "ticket"));
		rm.register(sidebar);
		sidebar.simulateNavigation("ticket", Map.of());
		int before = deliveries.size();

		sidebar.rename("Ticket 4712");
		assertEquals("A change of the title alone was not delivered.", before + 1, deliveries.size());
		Delivery renamed = deliveries.get(deliveries.size() - 1);
		assertEquals("ticket", renamed.url());
		assertEquals("Ticket 4712 – Demo", renamed.title());
		assertTrue("A change of the title alone must not push a history entry.", renamed.replace());

		sidebar.rename("Ticket 4712");
		assertEquals("A report changing neither URL nor title was delivered.", before + 1,
			deliveries.size());
	}

	/**
	 * Tests that a page loaded for a URL is told the title of its display, even where the display
	 * leaves the URL as the client shows it.
	 */
	public void testAdoptedUrlDeliversTitle() {
		RouteManager rm = new RouteManager();
		rm.setApplicationTitle(ResKey.text("Demo"));
		List<Delivery> deliveries = new ArrayList<>();
		rm.setUrlChangeHandler((url, title, replace) -> deliveries.add(new Delivery(url, title, replace)));
		MockParticipant sidebar = labelled("Explore",
			RoutePattern.compile("/explore", "explore"),
			RoutePattern.compile("/listings", "listings"));
		rm.register(sidebar);
		sidebar.simulateNavigation("explore", Map.of());

		// A reload of the window: the client shows the title the page was loaded with.
		rm.adoptUrl("explore");
		rm.resolvePending();
		deliveries.clear();
		rm.finishAdoption();
		assertEquals(List.of(new Delivery("explore", "Explore – Demo", true)), deliveries);

		// A move within the history: the client shows the title of the display it left, which is
		// the one the display still names.
		deliveries.clear();
		rm.navigateToRoute("explore");
		rm.finishAdoption();
		assertEquals("An unchanged title was delivered again.", List.of(), deliveries);
	}

	/**
	 * Tests that the participants inside one that keeps its content out of the title contribute
	 * their segments to the URL but not their labels to the title, and that the title is composed
	 * from the displayed participants while no titling source is installed.
	 */
	public void testFinalTitleHidesInnerLabels() {
		RouteManager rm = new RouteManager();
		rm.setApplicationTitle(ResKey.text("Demo"));
		List<Delivery> deliveries = new ArrayList<>();
		rm.setUrlChangeHandler((url, title, replace) -> deliveries.add(new Delivery(url, title, replace)));

		MockParticipant frame = labelled("Anna Meier", RoutePattern.compile("/person", "person"));
		MockParticipant tabs = labelled("Details", RoutePattern.compile("/details", "details"));
		rm.setDisplayedParticipants(() -> List.of(frame, tabs));
		rm.register(frame);
		rm.register(tabs);
		frame.simulateNavigation("person", Map.of());
		tabs.simulateNavigation("details", Map.of());
		assertEquals("Without a titling source, the displayed participants title the page.",
			"Details – Demo", rm.currentTitle());

		// The source a display installs: the tabs lie inside the frame.
		rm.setTitlingParticipants(() -> frame.titlesContent() ? List.of(frame, tabs) : List.of(frame));
		assertEquals("By default, the content refines the title.", "Details – Demo", rm.currentTitle());

		frame._titlesContent = false;
		frame.rename("Anna Meier");
		assertEquals("Anna Meier – Demo", rm.currentTitle());
		Delivery last = deliveries.get(deliveries.size() - 1);
		assertEquals("The URL lost the segment of the participant inside.", "person/details", last.url());
		assertEquals("Anna Meier – Demo", last.title());
	}

	/**
	 * Tests that a display holding a URL is titled with the application title alone.
	 */
	public void testHeldUrlHasApplicationTitle() {
		RouteManager rm = new RouteManager();
		rm.setApplicationTitle(ResKey.text("Demo"));
		MockParticipant login = labelled("Login", RoutePattern.compile("/login", "login"));
		rm.holdUrl("explore");
		rm.register(login);
		login.simulateNavigation("login", Map.of());
		assertEquals("Demo", rm.currentTitle());
	}

	/**
	 * Tests that a page loaded under its page path reports that path, not the empty URL, when the
	 * title of its display is reported.
	 */
	public void testPagePathSurvivesTitle() {
		RouteManager rm = new RouteManager();
		rm.setApplicationTitle(ResKey.text("Demo"));
		rm.setPagePath(PAGE);
		List<Delivery> deliveries = new ArrayList<>();
		rm.setUrlChangeHandler((url, title, replace) -> deliveries.add(new Delivery(url, title, replace)));

		rm.adoptUrl(PAGE);
		MockParticipant view = labelled("Browse");
		rm.register(view);
		rm.resolvePending();
		rm.finishAdoption();

		assertEquals(PAGE, rm.currentUrl());
		assertEquals(List.of(new Delivery(PAGE, "Browse – Demo", true)), deliveries);

		view.rename("Browse all");
		assertEquals(new Delivery(PAGE, "Browse all – Demo", true), deliveries.get(deliveries.size() - 1));
	}

	/**
	 * Tests that the routes inside a page follow its page path, and that a deep link into the page is
	 * resolved from behind it.
	 */
	public void testPagePathRoute() {
		RouteManager rm = new RouteManager();
		rm.setPagePath(PAGE);
		List<String> urls = new ArrayList<>();
		rm.setUrlChangeHandler((url, title, replace) -> urls.add(url));

		rm.adoptUrl(PAGE + "/property/42");
		MockParticipant sidebar = new MockParticipant(List.of(
			RoutePattern.compile("/explore", "explore"),
			RoutePattern.compile("/property/:id", "detail")));
		rm.register(sidebar);
		rm.finishAdoption();

		assertEquals("detail", sidebar.lastActivation().itemId());
		assertEquals("42", sidebar.lastActivation().params().get("id"));
		assertEquals(PAGE + "/property/42", rm.currentUrl());
		assertEquals("The client already shows the adopted URL.", List.of(), urls);

		sidebar.simulateNavigation("explore", Map.of());
		assertEquals(List.of(PAGE + "/explore"), urls);
	}

	/**
	 * Tests that a URL the client moves to within the history of a page is resolved from behind its
	 * page path.
	 */
	public void testPagePathNavigateToRoute() {
		RouteManager rm = new RouteManager();
		rm.setPagePath(PAGE);
		MockParticipant sidebar = new MockParticipant(List.of(
			RoutePattern.compile("/explore", "explore"),
			RoutePattern.compile("/listings", "listings")));
		rm.register(sidebar);
		sidebar.simulateNavigation("explore", Map.of());
		assertEquals(PAGE + "/explore", rm.currentUrl());

		List<String> urls = new ArrayList<>();
		rm.setUrlChangeHandler((url, title, replace) -> urls.add(url));
		rm.navigateToRoute(PAGE + "/listings");
		rm.finishAdoption();

		assertEquals("listings", sidebar.lastActivation().itemId());
		assertEquals(PAGE + "/listings", rm.currentUrl());
		assertEquals("The client already shows the URL it moved to.", List.of(), urls);
	}

	/**
	 * Tests that the query of a page addressed by its page path alone is offered to the
	 * participants and composed behind the page path.
	 */
	public void testPagePathQuery() {
		RouteManager rm = new RouteManager();
		rm.setPagePath(PAGE);
		QueryParticipant filter = new QueryParticipant("q");
		rm.register(filter);

		rm.adoptUrl(PAGE + "?q=x%20y");
		rm.resolvePending();
		rm.finishAdoption();

		assertEquals(Map.of("q", "x y"), filter.activatedQuery());
		assertEquals(PAGE + "?q=x+y", rm.currentUrl());
	}

	/**
	 * Tests that a URL naming another page offers nothing of it to the display, which reports the URL
	 * of its own page.
	 */
	public void testPagePathOtherPage() {
		RouteManager rm = new RouteManager();
		rm.setPagePath(PAGE);
		List<String> urls = new ArrayList<>();
		rm.setUrlChangeHandler((url, title, replace) -> urls.add(url));
		MockParticipant sidebar = new MockParticipant(List.of(
			RoutePattern.compile("/explore", "explore")));
		QueryParticipant filter = new QueryParticipant("q");
		rm.register(sidebar);
		rm.register(filter);

		rm.navigateToRoute(PAGE + "x/explore?q=a");
		rm.finishAdoption();
		rm.navigateToRoute("explore?q=a");
		rm.finishAdoption();

		assertNull(sidebar.lastActivation());
		assertNull(filter.activatedQuery());
		assertEquals(PAGE, rm.currentUrl());
		assertEquals(List.of(PAGE, PAGE), urls);
	}

	/**
	 * Tests that a page path is held with the URL, as the client shows it.
	 */
	public void testPagePathHeld() {
		RouteManager rm = new RouteManager();
		rm.setPagePath(PAGE);
		rm.holdUrl(PAGE + "/explore");
		assertEquals(PAGE + "/explore", rm.currentUrl());
	}

	/**
	 * Tests that going back and forward opens the page of the address, although the address carries a
	 * value in front of the navigation item, whichever of the two registered first.
	 */
	public void testValueInFrontOfItem() {
		doTestValueInFrontOfItem(true);
		doTestValueInFrontOfItem(false);
	}

	private void doTestValueInFrontOfItem(boolean sidebarFirst) {
		RouteManager rm = new RouteManager();
		List<String> urls = new ArrayList<>();
		MockParticipant area = binding("area/:area");
		PageParticipant sidebar = new PageParticipant(rm, "search", "dates");
		showing(rm, area, sidebar);
		rm.register(sidebarFirst ? sidebar : area);
		rm.register(sidebarFirst ? area : sidebar);
		area.simulateNavigation("area/:area", Map.of("area", "1"));
		sidebar.simulateNavigation("dates", Map.of());
		assertEquals("area/1/dates", rm.currentUrl());

		rm.setUrlChangeHandler((url, title, replace) -> urls.add(url));

		navigate(rm, "area/1/search");
		assertEquals("Back does not open the item of the address.", "area/1/search", rm.currentUrl());
		navigate(rm, "area/1/dates");
		assertEquals("Forward does not open the item of the address.", "area/1/dates", rm.currentUrl());
		navigate(rm, "area/2/search");
		assertEquals("Value and item do not change together.", "area/2/search", rm.currentUrl());

		assertEquals("An address the display reproduces needs no correction.", List.of(), urls);
	}

	/**
	 * Tests that two nested bindings take up their own values, also where both change at once and
	 * where the inner one registered first.
	 */
	public void testNestedBindings() {
		RouteManager rm = new RouteManager();
		MockParticipant outer = binding(":outer");
		MockParticipant inner = binding(":inner");
		showing(rm, outer, inner);
		rm.register(inner);
		rm.register(outer);

		navigate(rm, "1/a");
		assertEquals("1", outer.lastActivation().params().get("outer"));
		assertEquals("a", inner.lastActivation().params().get("inner"));
		assertEquals("1/a", rm.currentUrl());

		navigate(rm, "2/b");
		assertEquals("2/b", rm.currentUrl());
	}

	/**
	 * Tests that a binding consisting of a parameter alone behind a sidebar gets its own segment and
	 * never the one of the item, whether it is displayed already or appears with the item.
	 */
	public void testBareParameterBehindItem() {
		RouteManager rm = new RouteManager();
		MockParticipant term = binding(":term");
		MockParticipant day = binding(":day");
		PageParticipant sidebar = new PageParticipant(rm, "search", "dates")
			.with("search", term)
			.with("dates", day);
		MockParticipant area = binding("area/:area");
		showing(rm, area, sidebar);
		rm.register(day);
		rm.register(sidebar);
		rm.register(area);
		sidebar.simulateNavigation("dates", Map.of());
		day.simulateNavigation(":day", Map.of("day", "monday"));

		navigate(rm, "area/1/dates/friday");
		assertEquals("The binding took up a segment of another one.", "friday",
			day.lastActivation().params().get("day"));
		assertEquals("area/1/dates/friday", rm.currentUrl());

		navigate(rm, "area/2/search/tree");
		assertEquals("tree", term.lastActivation().params().get("term"));
		assertEquals("The binding of the page left was offered a segment.", "friday",
			day.lastActivation().params().get("day"));
		assertEquals("area/2/search/tree", rm.currentUrl());
	}

	/**
	 * Tests that a participant an activation brings into the display is asked at its place: the ones
	 * in front of it come first, although it registers before they are asked.
	 */
	public void testParticipantBroughtInIsAskedAtItsPlace() {
		RouteManager rm = new RouteManager();
		MockParticipant value = binding(":value");
		PageParticipant tabs = new PageParticipant(rm, "details", "history");
		// The item registers its content from the last participant to the first.
		PageParticipant sidebar = new PageParticipant(rm, "start", "ticket").with("ticket", tabs, value);
		showing(rm, sidebar);
		rm.register(sidebar);
		sidebar.simulateNavigation("start", Map.of());

		navigate(rm, "ticket/history/7");

		assertEquals("history", tabs.lastActivation().itemId());
		assertEquals("7", value.lastActivation().params().get("value"));
		assertEquals("ticket/history/7", rm.currentUrl());
	}

	/**
	 * Tests that a participant an activation brings into the display in front of the one activated
	 * is not offered a segment that follows it.
	 */
	public void testParticipantBroughtInFrontIsNotAsked() {
		RouteManager rm = new RouteManager();
		List<RoutingParticipant> displayed = new ArrayList<>();
		MockParticipant appBar = binding(":filter");
		MockParticipant tabs = new MockParticipant(List.of(RoutePattern.compile("details", "details")));
		MockParticipant sidebar = new MockParticipant(List.of(RoutePattern.compile("ticket", "ticket"))) {
			@Override
			public void activateRoute(RouteMatch match) {
				super.activateRoute(match);
				rm.register(appBar);
				displayed.add(0, appBar);
			}
		};
		displayed.addAll(List.of(sidebar, tabs));
		rm.setDisplayedParticipants(() -> new ArrayList<>(displayed));
		rm.register(sidebar);
		rm.register(tabs);

		navigate(rm, "ticket/details");

		assertNull("A segment behind the item was offered to a participant in front of it.",
			appBar.lastActivation());
		assertEquals("ticket/details", rm.currentUrl());
	}

	/**
	 * Tests that a participant an activation removes from the display is not asked afterwards.
	 */
	public void testParticipantRemovedByActivationIsNotAsked() {
		RouteManager rm = new RouteManager();
		MockParticipant left = binding(":left");
		PageParticipant sidebar = new PageParticipant(rm, "search", "dates").with("dates", left);
		showing(rm, sidebar);
		rm.register(sidebar);
		rm.register(left);
		sidebar.simulateNavigation("dates", Map.of());

		navigate(rm, "search/tree");

		assertNull(left.lastActivation());
		assertEquals("search", rm.currentUrl());
	}

	/**
	 * Tests that a drill-down path behind a sidebar takes up all its routes, and what is displayed
	 * inside it the segment behind them, wherever the sidebar and the path registered.
	 */
	public void testPathBehindItem() {
		RouteManager rm = new RouteManager();
		SequenceParticipant path = new SequenceParticipant(List.of(
			RoutePattern.compile("person/:person", "person"),
			RoutePattern.compile("order/:order", "order")));
		MockParticipant position = binding(":position");
		PageParticipant sidebar = new PageParticipant(rm, "start", "people").with("people", path, position);
		MockParticipant area = binding("area/:area");
		showing(rm, area, sidebar);
		rm.register(sidebar);
		rm.register(area);
		sidebar.simulateNavigation("start", Map.of());

		navigate(rm, "area/1/people/person/1/order/7/3");

		assertEquals(List.of("person=1", "order=7"), path.activations());
		assertEquals("3", position.lastActivation().params().get("position"));
	}

	/**
	 * Tests that a participant appearing because the query of the URL is taken up is offered the path
	 * in its turn, behind the participants in front of it.
	 */
	public void testParticipantBroughtInByQueryIsAskedAtItsPlace() {
		RouteManager rm = new RouteManager();
		MockParticipant value = binding(":value");
		MockParticipant sidebar = new MockParticipant(List.of(RoutePattern.compile("ticket", "ticket")));
		QueryParticipant mode = new QueryParticipant("mode") {
			@Override
			public void activateQuery(Map<String, String> query) {
				super.activateQuery(query);
				rm.register(value);
			}
		};
		rm.register(mode);
		rm.register(sidebar);
		rm.setDisplayedParticipants(() -> List.of(mode, sidebar, value));

		navigate(rm, "ticket/7?mode=edit");

		assertEquals("7", value.lastActivation().params().get("value"));
		assertEquals("ticket/7?mode=edit", rm.currentUrl());
	}

	/**
	 * Tests that a refusal in the middle of the URL ends the resolution: nothing behind it is taken
	 * up, and the address kept is the one of the display.
	 */
	public void testVetoBehindActivatedValue() {
		RouteManager rm = new RouteManager();
		MockParticipant area = binding("area/:area");
		VetoingParticipant sidebar = new VetoingParticipant(List.of(
			RoutePattern.compile("search", "search"),
			RoutePattern.compile("dates", "dates")));
		MockParticipant value = binding(":value");
		showing(rm, area, sidebar, value);
		rm.register(value);
		rm.register(sidebar);
		rm.register(area);
		area.simulateNavigation("area/:area", Map.of("area", "1"));
		sidebar.simulateNavigation("dates", Map.of());
		sidebar._veto = true;

		try {
			rm.navigateToRoute("area/1/search/7");
			fail("The refusal must be reported.");
		} catch (ChannelVetoException ex) {
			assertSame(sidebar._thrown, ex);
		}
		rm.cancelAdoption();

		assertNull("Nothing more of a refused URL is taken up.", value.lastActivation());
		assertEquals("area/1/dates", rm.currentUrl());
		assertEquals("The client is left with another address than the display composes.",
			"area/1/dates", rm.shownUrl());

		// The user has decided about the changes, and the move is made again.
		sidebar._veto = false;
		navigate(rm, "area/1/search/7");
		assertEquals("area/1/search/7", rm.currentUrl());
	}

	/**
	 * Tests that a display replacing its participant over every activation, without taking up a
	 * segment, does not keep the resolution going forever.
	 */
	public void testEndlessDisplayChangeTerminates() {
		RouteManager rm = new RouteManager();
		List<RoutingParticipant> displayed = new ArrayList<>();
		int[] activations = { 0 };

		class Replacing extends MockParticipant {

			Replacing() {
				super(List.of(RoutePattern.compile("*", "any")));
			}

			@Override
			public void activateRoute(RouteMatch match) {
				if (++activations[0] > 10_000) {
					throw new IllegalStateException("The resolution does not end.");
				}
				rm.unregister(this);
				Replacing next = new Replacing();
				displayed.set(0, next);
				rm.register(next);
			}
		}

		Replacing first = new Replacing();
		displayed.add(first);
		rm.setDisplayedParticipants(() -> new ArrayList<>(displayed));
		rm.register(first);

		navigate(rm, "anything");

		assertTrue("The route was not activated.", activations[0] > 0);
		assertFalse(rm.isAdopting());
		assertEquals("", rm.currentUrl());
	}

	/**
	 * Tests that a page built for a URL reads it in display order, whatever the order is in which its
	 * participants register.
	 */
	public void testPageLoadReadsInDisplayOrder() {
		doTestPageLoad(List.of(0, 1, 2));
		doTestPageLoad(List.of(2, 1, 0));
		doTestPageLoad(List.of(1, 2, 0));
	}

	private void doTestPageLoad(List<Integer> registrationOrder) {
		RouteManager rm = new RouteManager();
		List<String> urls = new ArrayList<>();
		rm.setUrlChangeHandler((url, title, replace) -> urls.add(url));
		MockParticipant area = binding("area/:area");
		PageParticipant sidebar = new PageParticipant(rm, "search", "dates");
		MockParticipant value = binding(":value");
		MockParticipant[] display = { area, sidebar, value };
		showing(rm, display);

		rm.adoptUrl("area/1/search/7");
		registrationOrder.forEach(n -> rm.register(display[n]));
		rm.resolvePending();
		rm.finishAdoption();

		assertEquals("area/1/search/7", rm.currentUrl());
		assertEquals("7", value.lastActivation().params().get("value"));
		assertEquals(List.of(), urls);
	}

	/**
	 * Tests that participants appearing only while the page is written take up what is left of the URL
	 * in display order, not in the order in which they register, and that one the user does not see
	 * takes up nothing.
	 */
	public void testParticipantsOfWrittenPage() {
		RouteManager rm = new RouteManager();
		PageParticipant sidebar = new PageParticipant(rm, "start", "ticket");
		MockParticipant hidden = binding(":hidden");
		MockParticipant value = binding(":value");
		PageParticipant tabs = new PageParticipant(rm, "details", "history");
		List<RoutingParticipant> displayed = new ArrayList<>(List.of(sidebar));
		rm.setDisplayedParticipants(() -> new ArrayList<>(displayed));

		rm.adoptUrl("ticket/history/7");
		rm.register(sidebar);
		rm.resolvePending();

		// The page is written.
		displayed.addAll(List.of(tabs, value));
		rm.register(hidden);
		rm.register(value);
		rm.register(tabs);
		rm.finishAdoption();

		assertNull(hidden.lastActivation());
		assertEquals("ticket/history/7", rm.currentUrl());
	}

	/**
	 * Tests that a failure of a participant appearing while the page is written does not break the
	 * page, and that the address is corrected to what it displays.
	 */
	public void testFailureOfWrittenPage() {
		RouteManager rm = new RouteManager();
		List<String> urls = new ArrayList<>();
		rm.setUrlChangeHandler((url, title, replace) -> urls.add(url));
		MockParticipant sidebar = binding("ticket");
		VetoingParticipant tabs = new VetoingParticipant(List.of(RoutePattern.compile("history", "history")));
		tabs._failure = new IllegalStateException("Cannot show history.");

		rm.adoptUrl("ticket/history");
		rm.register(sidebar);
		rm.resolvePending();
		rm.register(tabs);
		rm.finishAdoption();

		assertEquals(List.of("ticket"), urls);
		assertFalse(rm.isAdopting());
	}

	/**
	 * Tests that content is postponed until its participant was asked, and created at the latest when
	 * the URL was read or refused.
	 */
	public void testPostponedContent() {
		RouteManager rm = new RouteManager();
		MockParticipant sidebar = binding("ticket");
		MockParticipant tabs = binding("history");
		int[] created = { 0 };
		Runnable create = () -> created[0]++;
		rm.register(sidebar);
		rm.register(tabs);
		assertFalse("No URL is adopted.", rm.postponeContent(tabs, create));

		rm.adoptUrl("ticket/history");
		assertTrue(rm.postponeContent(tabs, create));
		assertFalse("A participant outside the page is not asked.",
			rm.postponeContent(binding("other"), create));
		assertEquals(0, created[0]);
		rm.resolvePending();
		assertEquals(1, created[0]);
		assertFalse("The URL was read.", rm.postponeContent(tabs, create));
		rm.finishAdoption();
		assertEquals(1, created[0]);

		// Refused before it was read, by unsaved changes in a dialog.
		rm.adoptUrl("ticket/history");
		assertTrue(rm.postponeContent(tabs, create));
		rm.refuseAdoption();
		assertEquals(2, created[0]);

		rm.adoptUrl("");
		assertFalse("The URL names nothing.", rm.postponeContent(tabs, create));
		rm.finishAdoption();
	}

	/** Moves to the given URL like the browser does over its back and forward buttons. */
	private static void navigate(RouteManager rm, String url) {
		rm.navigateToRoute(url);
		rm.finishAdoption();
	}

	/** A participant with the given route alone, which also identifies it. */
	private static MockParticipant binding(String route) {
		return new MockParticipant(List.of(RoutePattern.compile(route, route)));
	}

	/** Lets the display of the given manager consist of the given participants and their content. */
	private static void showing(RouteManager rm, MockParticipant... participants) {
		rm.setDisplayedParticipants(() -> {
			List<RoutingParticipant> result = new ArrayList<>();
			for (MockParticipant participant : participants) {
				PageParticipant.collect(result, participant);
			}
			return result;
		});
	}

	/**
	 * The page path of a page in the tests, consisting of several segments.
	 */
	private static final String PAGE = "demo/browse.view.xml";

	/**
	 * The suite of tests.
	 *
	 * <p>
	 * The page title is resolved by {@link com.top_logic.util.Resources}, which the services of the
	 * test setup provide.
	 * </p>
	 */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(new TestSuite(TestRouteManager.class),
				ResourcesModule.Module.INSTANCE));
	}

	/**
	 * A participant that takes up routes like a {@link MockParticipant}, refuses them while it holds
	 * unsaved input, and fails to take them up while it is given a failure.
	 */
	static class VetoingParticipant extends MockParticipant {

		boolean _veto;

		ChannelVetoException _thrown;

		RuntimeException _failure;

		VetoingParticipant(List<RoutePattern> routes) {
			super(routes);
		}

		@Override
		public void activateRoute(RouteMatch match) {
			if (_failure != null) {
				throw _failure;
			}
			if (_veto) {
				_thrown = new ChannelVetoException(List.of(), () -> {
					// Nothing to retry in the test.
				});
				throw _thrown;
			}
			super.activateRoute(match);
		}
	}

	/**
	 * A participant whose activation brings another one into the display, as materializing the view a
	 * sidebar item names does.
	 */
	static class MountingParticipant extends MockParticipant {

		private final RouteManager _manager;

		private final RoutingParticipant _mounted;

		MountingParticipant(List<RoutePattern> routes, RouteManager manager, RoutingParticipant mounted) {
			super(routes);
			_manager = manager;
			_mounted = mounted;
		}

		@Override
		public void activateRoute(RouteMatch match) {
			super.activateRoute(match);
			_manager.register(_mounted);
		}
	}

	/**
	 * A participant displaying one of several items, each with participants of its own inside, as a
	 * sidebar or a tab bar does: activating an item exchanges the content.
	 */
	static class PageParticipant extends MockParticipant {

		private final RouteManager _manager;

		private final Map<String, List<MockParticipant>> _content = new HashMap<>();

		private String _item;

		PageParticipant(RouteManager manager, String... items) {
			super(Stream.of(items).map(item -> RoutePattern.compile(item, item)).toList());
			_manager = manager;
		}

		/** Displays the given participants inside the given item. */
		PageParticipant with(String item, MockParticipant... content) {
			_content.put(item, List.of(content));
			return this;
		}

		@Override
		void simulateNavigation(String itemId, Map<String, String> params) {
			_item = itemId;
			super.simulateNavigation(itemId, params);
		}

		@Override
		public void activateRoute(RouteMatch match) {
			super.activateRoute(match);
			if (match.itemId().equals(_item)) {
				return;
			}
			content().forEach(_manager::unregister);
			_item = match.itemId();
			// Against the display order, which registering does not have to follow.
			List<MockParticipant> entering = new ArrayList<>(content());
			Collections.reverse(entering);
			entering.forEach(_manager::register);
		}

		private List<MockParticipant> content() {
			return _content.getOrDefault(_item, List.of());
		}

		/** Adds the given participant and what it displays inside, in display order. */
		static void collect(List<RoutingParticipant> result, MockParticipant participant) {
			result.add(participant);
			if (participant instanceof PageParticipant page) {
				for (MockParticipant inner : page.content()) {
					collect(result, inner);
				}
			}
		}
	}

	/**
	 * A participant whose state travels in a query parameter, as a filter term does.
	 */
	static class QueryParticipant extends MockParticipant {

		private final String _name;

		private String _value;

		private Map<String, String> _activatedQuery;

		private Map<String, String> _resetQuery;

		private boolean _clearOnReset;

		QueryParticipant(String name) {
			super(List.of());
			_name = name;
		}

		@Override
		public void activateQuery(Map<String, String> query) {
			_activatedQuery = query;
			String value = query.get(_name);
			if (value != null) {
				setValue(value);
			}
		}

		@Override
		public RouteSegment activeRouteSegment() {
			return _value == null ? null : new RouteSegment("", Map.of(_name, _value));
		}

		@Override
		public void resetQuery(Map<String, String> query) {
			_resetQuery = query;
			if (_clearOnReset && !query.containsKey(_name)) {
				setValue(null);
			}
		}

		/**
		 * The query of the URL taken up last, or {@code null} while there was none.
		 */
		Map<String, String> resetQuery() {
			return _resetQuery;
		}

		/**
		 * Gives up the value for a URL without the parameter.
		 */
		void clearOnReset() {
			_clearOnReset = true;
		}

		/**
		 * The query this participant was offered, or {@code null} while it was offered none.
		 */
		Map<String, String> activatedQuery() {
			return _activatedQuery;
		}

		/**
		 * Sets the value the participant contributes and reports the change.
		 */
		void setValue(String value) {
			_value = value;
			RouteSegment segment = activeRouteSegment();
			notifyRouteChange(segment != null ? segment : new RouteSegment(""));
		}
	}

	/**
	 * A participant that takes up route after route of one URL, as a drill-down path does.
	 */
	static class SequenceParticipant extends MockParticipant {

		private final List<String> _activations = new ArrayList<>();

		SequenceParticipant(List<RoutePattern> routes) {
			super(routes);
		}

		@Override
		public boolean acceptsRouteSequence() {
			return true;
		}

		@Override
		public void activateRoute(RouteMatch match) {
			super.activateRoute(match);
			match.params().forEach((name, value) -> _activations.add(name + "=" + value));
		}

		List<String> activations() {
			return _activations;
		}
	}
}
