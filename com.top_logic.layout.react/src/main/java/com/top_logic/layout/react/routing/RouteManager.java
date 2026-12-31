/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.routing;

import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;

import com.top_logic.basic.Logger;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.react.I18NConstants;
import com.top_logic.layout.react.dirty.ChannelVetoException;
import com.top_logic.util.Resources;

/**
 * Central coordination service for URL routing in the React view system.
 *
 * <p>
 * Manages the set of registered {@link RoutingParticipant}s, composes the current URL from their
 * active segments, and resolves the URL a page is opened with or moved to by matching its segments
 * against participant route declarations.
 * </p>
 *
 * <p>
 * A segment contributes a path, query parameters, or both. The path is positional - it is consumed
 * by the participants in the order the display contains them - while a query parameter names its
 * meaning itself and is therefore offered to every participant, which is what
 * {@link RoutingParticipant#activateQuery(Map)} does. A change that leaves the path as it is and
 * alters only the query is reported as a replacement: refining what a view shows is not a page the
 * user navigated to.
 * </p>
 *
 * <p>
 * Registration follows the display: a participant registers when its control is attached and
 * unregisters when it is detached. The composed URL is built from the participants the display
 * currently contains, in the order in which the display contains them - see
 * {@link #setDisplayedParticipants(Supplier)}. Only a registered participant contributes: one that is
 * detached has left the display, even where the container that showed it still holds it in its state
 * at that moment.
 * </p>
 *
 * <p>
 * A URL is read in the same order it is composed in, see {@link #resolvePending()}: the
 * participants are asked for its segments in display order, and where one that took up a segment
 * changes what is displayed, the reading goes on with what is displayed behind it then. The order in
 * which participants register has no influence. That holds for a page opened with a URL, for a
 * reload, and for a move through the browser history alike.
 * </p>
 *
 * <p>
 * Content shown on top of the page without being part of it - a modal dialog - has no address: a
 * participant inside it does not register at all, see {@link #setOutsidePage(Predicate)}.
 * </p>
 *
 * <p>
 * A display that is not the application - a login page shown to a visitor in place of what the URL
 * names - takes up no URL at all: it {@link #holdUrl(String) holds} the requested one, so that the
 * address the user asked for survives a display that can neither reproduce nor describe it.
 * </p>
 *
 * <p>
 * Together with the URL, the manager composes the {@link #currentTitle() title} of the page it
 * names, from the {@link RoutingParticipant#activeRouteLabel() labels} of the same participants -
 * except those a participant around them keeps out of the title, see
 * {@link #setTitlingParticipants(Supplier)} - and reports it with every URL change. A change of the
 * title alone - the display renames what it shows without moving away from it - is reported as a
 * replacement of the URL the client shows already.
 * </p>
 *
 * <p>
 * The routes of the participants address the inside of one page. A page that is not the
 * application's default one is named by a {@link #setPagePath(String) page path} in front of them,
 * which every URL the manager reports or answers carries and every URL it is handed is expected to
 * carry - the URL as the client shows it. A URL naming another page addresses nothing of this one.
 * </p>
 *
 * @see RoutingParticipant
 * @see RoutePattern
 */
public final class RouteManager {

	/** Separates the query string from the path of a URL. */
	private static final char QUERY_START = '?';

	/** Separates the parameters of a query string from each other. */
	private static final char PARAM_SEPARATOR = '&';

	/** Separates the name of a query parameter from its value. */
	private static final char VALUE_SEPARATOR = '=';

	/** Separates the segments of a URL path from each other. */
	private static final char PATH_SEPARATOR = '/';

	/**
	 * The number of routes in a row that may be activated without taking up a segment of the URL
	 * being resolved.
	 *
	 * <p>
	 * A route matching without taking up a segment - a {@link RoutePattern#isWildcard() wildcard} -
	 * leaves the URL as it is. A display exchanging its participants over each such activation would
	 * have the URL offered to it forever.
	 * </p>
	 *
	 * @see #resolvePending()
	 */
	private static final int MAX_ACTIVATIONS_WITHOUT_PROGRESS = 100;

	/**
	 * The path naming the page whose display the participants form, empty for the application's
	 * default page.
	 */
	private String _pagePath = "";

	private final List<RoutingParticipant> _participants = new ArrayList<>();

	private final RouteChangeListener _internalListener = this::onParticipantRouteChange;

	private String _pendingUrl;

	private Map<String, String> _pendingQuery = Map.of();

	private RouteUrlChangeHandler _urlChangeHandler;

	private boolean _suppressNotifications;

	/**
	 * The number of {@link #beginNavigation() navigations} open. While there is one, no URL change
	 * is reported.
	 */
	private int _navigationDepth;

	/** The {@link #beginPassage(Function) passages} open, each of them counted as a navigation, too. */
	private final List<Passage> _passages = new ArrayList<>();

	/**
	 * Whether a passage waits for the navigation around it to report its address, see
	 * {@link Passage#announce()}.
	 */
	private boolean _announcePassage;

	/**
	 * Whether the URL reported when the navigations open have ended replaces the one the client shows,
	 * see {@link Passage#endReplacing()}.
	 */
	private boolean _replaceNext;

	private String _lastNotifiedUrl;

	/**
	 * The title last reported with a URL, empty where the client shows the title its page was loaded
	 * with - which is what an empty title asks the client to show.
	 */
	private String _lastNotifiedTitle = "";

	private ResKey _applicationTitle;

	private Supplier<List<RoutingParticipant>> _displayedParticipants;

	private Supplier<List<RoutingParticipant>> _titlingParticipants;

	private Predicate<RoutingParticipant> _contentCreator;

	private Predicate<RoutingParticipant> _outsidePage;

	private boolean _adopting;

	private boolean _holding;

	private String _heldUrl = "";

	private long _adoptionId;

	private int _activationDepth;

	/**
	 * Whether the query of the URL being adopted was offered to the participants registered. One
	 * registering afterwards is offered the query when it registers.
	 */
	private boolean _queryOffered;

	/**
	 * Whether the URL being adopted was read, see {@link #resolvePending()}. Until then, a
	 * participant may still be told to display something else than the one it starts with.
	 */
	private boolean _resolved;

	/** The participants the path of the URL being adopted was offered to. */
	private final Set<RoutingParticipant> _asked = Collections.newSetFromMap(new IdentityHashMap<>());

	/**
	 * What the participants still to be asked display once it is known what the URL names for them,
	 * see {@link #postponeContent(RoutingParticipant, Runnable)}.
	 */
	private final Map<RoutingParticipant, Runnable> _postponedContent = new LinkedHashMap<>();

	/**
	 * The number of routes activated in a row without taking up a segment of the pending URL, see
	 * {@link #MAX_ACTIVATIONS_WITHOUT_PROGRESS}.
	 */
	private int _activationsWithoutProgress;

	private final Set<RoutingParticipant> _activatedWhileAdopting =
		Collections.newSetFromMap(new IdentityHashMap<>());

	/**
	 * The participants that have ever been registered with this manager.
	 *
	 * <p>
	 * A participant registering for the first time while a URL is adopted belongs to a display built
	 * for that URL, see {@link #register(RoutingParticipant)}. Held weakly, so that a display that is
	 * gone is not kept alive.
	 * </p>
	 */
	private final Set<RoutingParticipant> _known = Collections.newSetFromMap(new WeakHashMap<>());

	private final Set<RoutingParticipant> _registeredWhileAdopting =
		Collections.newSetFromMap(new IdentityHashMap<>());

	/**
	 * Creates a new {@link RouteManager}.
	 */
	public RouteManager() {
		// Default constructor.
	}

	/**
	 * Registers a {@link RoutingParticipant} and subscribes to its route changes.
	 *
	 * <p>
	 * Registering takes up nothing of the path of a URL being adopted: the participant is asked for
	 * its segment at its place in the display, by {@link #resolvePending()}.
	 * </p>
	 *
	 * <p>
	 * A participant registering for the first time while a URL is adopted belongs to a display built
	 * for that URL - a page loaded into a window without a control tree - and keeps the value it
	 * establishes itself where the URL names none for it. A participant registering again - a page
	 * loaded into the control tree its window still holds - is
	 * {@link RoutingParticipant#resetRoute() reset} where the URL names none for it, see
	 * {@link #finishAdoption()}.
	 * </p>
	 *
	 * @param participant
	 *        The participant to register.
	 */
	public void register(RoutingParticipant participant) {
		if (isOutsidePage(participant)) {
			// Shown on top of the page, not as part of it: what it displays is no address of the page,
			// so it neither takes up a segment of a URL nor contributes one.
			return;
		}
		_participants.add(participant);
		participant.addRouteChangeListener(_internalListener);
		boolean firstRegistration = _known.add(participant);

		if (_holding) {
			// The display is not the application, so what it contains describes nothing about the
			// held URL: the participant is neither offered a segment of it nor asked to complete the
			// address bar or the title from what it shows.
			return;
		}

		if (_activationDepth > 0 || (_adopting && firstRegistration)) {
			// Brought into the display by an activation of the URL being adopted, or part of a display
			// built for that URL: it is part of the display the URL asked for, even where the URL says
			// nothing about it - its value is the one the display establishes itself - and must
			// therefore not be reset in finishAdoption(). A participant that merely re-registers while
			// a URL is adopted is not: a page loaded into the control tree its window still holds
			// attaches that tree, and everything it re-registers displays what the previous page left,
			// not what this URL asked for.
			_registeredWhileAdopting.add(participant);
		}

		if (_adopting) {
			// The path is offered to the participant at its place in the display. The query names its
			// parameters itself: once it was offered to the display, it reaches a participant
			// appearing later at once, wherever in the display that is.
			//
			// Nothing is reported: the display is still being built, and what it composes halfway
			// through describes neither the state the client asked for nor one it should be told
			// about. The URL the display arrives at is reported by finishAdoption().
			if (_queryOffered) {
				offerPendingQuery(participant);
			}
			return;
		}

		// A participant with a route of its own where no URL is being adopted - the item a sidebar
		// selects by default. The address bar is completed with it as a replacement rather than a
		// history entry, because nobody navigated there.
		if (contributes(participant.activeRouteSegment()) || participant.activeRouteLabel() != null) {
			notifyUrlChange(true);
		}
	}

	/**
	 * Unregisters a {@link RoutingParticipant} and unsubscribes from its route changes.
	 *
	 * <p>
	 * A participant that is not registered - one displayed outside the page, see
	 * {@link #setOutsidePage(Predicate)} - leaves nothing to correct.
	 * </p>
	 *
	 * @param participant
	 *        The participant to unregister.
	 */
	public void unregister(RoutingParticipant participant) {
		participant.removeRouteChangeListener(_internalListener);

		if (!_participants.remove(participant)) {
			return;
		}

		if (_holding) {
			// A held URL stays the one the client shows, whatever leaves the display that holds it.
			return;
		}

		if (_adopting) {
			// A display being built up for the URL the client shows exchanges what it displays -
			// a page loaded into an existing control tree re-attaches it, an activated route
			// replaces the content beside it - and the URL such a display composes halfway through
			// is nobody's address: while the tree is not walkable yet, it is not even the one the
			// client shows. The URL the display arrives at is reported by finishAdoption().
			return;
		}

		// The participant may have contributed a segment that is gone with it: a tab bar shown for
		// one case of a <switch>, for instance, leaves the display when another case is selected.
		// Its segment must not stay in the address bar, where it would point at something not
		// displayed - and would be silently dropped on the next reload. The container may still hold
		// it in its state at this moment (a closing dialog is detached before it is taken off the
		// dialog stack); the URL is composed from the registered participants, which it no longer is.
		//
		// Replacing rather than pushing: what disappeared from the display is not a navigation the
		// user should have to undo with the back button.
		notifyUrlChange(true);
	}

	/**
	 * Reports the URL the display composes after registered participants entered or left what the
	 * user sees.
	 *
	 * <p>
	 * A control may cover content it keeps attached - a form shows a message in place of its fields
	 * while it has no object. The participants in it stay registered, but they contribute only while
	 * they are {@link #setDisplayedParticipants(Supplier) displayed}. Like a participant that
	 * {@link #register(RoutingParticipant) registers}, one that is uncovered completes the address bar
	 * as a replacement rather than a history entry.
	 * </p>
	 *
	 * <p>
	 * While a URL is adopted, nothing is reported: {@link #finishAdoption()} reports the URL the
	 * display arrives at.
	 * </p>
	 */
	public void displayedParticipantsChanged() {
		if (_adopting) {
			return;
		}
		notifyUrlChange(true);
	}

	/**
	 * Installs the source of the participants the display currently contains, in display order.
	 *
	 * <p>
	 * The URL is composed from these, so a participant that has left the display contributes
	 * nothing, and the segment order follows the display hierarchy rather than the sequence in which
	 * the participants happened to register - which, for a lazily rendered tab or a re-entered view,
	 * is neither the display order nor free of what is no longer shown.
	 * </p>
	 *
	 * @param source
	 *        Supplier of the displayed participants, or {@code null} to compose from the registered
	 *        participants instead.
	 */
	public void setDisplayedParticipants(Supplier<List<RoutingParticipant>> source) {
		_displayedParticipants = source;
	}

	/**
	 * Installs what creates the content the display creates lazily, as far as reading a URL needs it.
	 *
	 * <p>
	 * A container may create what it displays only when it is written. The participants inside it are
	 * then missing in the {@link #setDisplayedParticipants(Supplier) displayed participants}, and a
	 * segment meant for one of them would be offered to a participant behind the container.
	 * {@link #resolvePending()} therefore has the content created before it goes on behind the
	 * container - but not before it asked the container itself, which would create the content of the
	 * start item where the URL names another one.
	 * </p>
	 *
	 * @param creator
	 *        Creates missing content in front of the given participant - anywhere in the display, if
	 *        called with {@code null} - and answers whether it did. Called again until nothing is
	 *        missing. {@code null} for a display that creates nothing lazily.
	 */
	public void setContentCreator(Predicate<RoutingParticipant> creator) {
		_contentCreator = creator;
	}

	/**
	 * Postpones creating the content a participant starts with until it is known whether the URL being
	 * adopted names another one.
	 *
	 * <p>
	 * A container that is a participant asks before it creates its content. The content is postponed
	 * while the URL has segments left and the participant was not asked for one yet.
	 * </p>
	 *
	 * @param participant
	 *        The participant about to create its content.
	 * @param createContent
	 *        Creates the content of the participant unless it exists. Called at the latest when the
	 *        URL was read or refused, if the participant is registered then.
	 * @return Whether the content is postponed. If not, the caller creates it now.
	 */
	public boolean postponeContent(RoutingParticipant participant, Runnable createContent) {
		if (!_adopting || _resolved || computeUnresolvedSegment().isEmpty()
			|| _asked.contains(participant) || !_participants.contains(participant)) {
			return false;
		}
		_postponedContent.put(participant, createContent);
		return true;
	}

	/**
	 * Creates the {@link #postponeContent(RoutingParticipant, Runnable) postponed} content.
	 */
	private void createPostponedContent() {
		while (!_postponedContent.isEmpty()) {
			Map<RoutingParticipant, Runnable> postponed = new LinkedHashMap<>(_postponedContent);
			_postponedContent.clear();
			postponed.forEach((participant, createContent) -> {
				if (_participants.contains(participant)) {
					createContent.run();
				}
			});
		}
	}

	/**
	 * Installs the source of the participants the {@link #currentTitle() title of the page} is
	 * composed from, in display order.
	 *
	 * <p>
	 * These are the {@link #setDisplayedParticipants(Supplier) displayed participants} except those
	 * inside the content of a participant whose {@link RoutingParticipant#titlesContent()} is
	 * {@code false}: what such a participant displays below itself does not rename the page it
	 * names.
	 * </p>
	 *
	 * @param source
	 *        Supplier of the participants that title the page, or {@code null} to title it from the
	 *        participants the URL is composed from.
	 */
	public void setTitlingParticipants(Supplier<List<RoutingParticipant>> source) {
		_titlingParticipants = source;
	}

	/**
	 * Installs the test whether a participant is displayed outside the page the URL addresses.
	 *
	 * <p>
	 * Content shown on top of the page without being part of it - a modal dialog - has no address
	 * of its own and names nothing of the page. A participant inside it is not registered: it is not
	 * offered a segment or the query of a URL that is adopted, and neither it nor its route changes
	 * reach the URL or the title of the page. It keeps working for its own display - a tab bar in a
	 * dialog switches its tabs - without the address bar following.
	 * </p>
	 *
	 * <p>
	 * Asked when a participant {@link #register(RoutingParticipant) registers}, which is when its
	 * control is attached and therefore already displayed where it belongs.
	 * </p>
	 *
	 * @param test
	 *        Whether a participant is displayed outside the page, or {@code null} for a display that
	 *        consists of the page alone.
	 */
	public void setOutsidePage(Predicate<RoutingParticipant> test) {
		_outsidePage = test;
	}

	/**
	 * Whether the given participant is displayed outside the page, see
	 * {@link #setOutsidePage(Predicate)}.
	 */
	private boolean isOutsidePage(RoutingParticipant participant) {
		Predicate<RoutingParticipant> test = _outsidePage;
		return test != null && test.test(participant);
	}

	/**
	 * Sets the path naming the page whose display the participants form.
	 *
	 * <p>
	 * A page that is not the application's default one is addressed by a path of its own - the view
	 * file it displays - in front of the routes of its participants. The {@link #currentUrl() current
	 * URL} starts with this path, followed by the composed routes, and a URL the client hands over -
	 * to {@link #adoptUrl(String)}, {@link #holdUrl(String)} or {@link #navigateToRoute(String)} - is
	 * resolved from behind it. A URL that does not start with it names another page, and none of its
	 * routes and parameters are offered to the display of this one.
	 * </p>
	 *
	 * <p>
	 * Set before a URL is taken up, because the URL is interpreted against it.
	 * </p>
	 *
	 * @param viewFile
	 *        The path naming the page (without leading slash, may consist of several segments), empty
	 *        or {@code null} for the application's default page.
	 */
	public void setPagePath(String viewFile) {
		_pagePath = viewFile == null ? "" : viewFile;
	}

	/**
	 * Begins adopting the URL the client displays.
	 *
	 * <p>
	 * Records the URL as the one the client shows, so that the display materializing into it is not
	 * reported back as a navigation, and keeps its segments for {@link #resolvePending()}, which hands
	 * them to the display once it is built. Pass the empty URL for a client that displays no route at all -
	 * the address bar is then completed from the display, in {@link #finishAdoption()}.
	 * </p>
	 *
	 * <p>
	 * Every adoption ends, either with {@link #finishAdoption()} once the display is complete, or
	 * with {@link #cancelAdoption()} where the URL was refused. Until it ends, the display change it
	 * causes is reported as a replacement rather than a history entry, and the URL the display
	 * composes is reported once, at the end - an adoption left open would keep the next navigation
	 * from being one.
	 * </p>
	 *
	 * <p>
	 * A query string is split off the URL and belongs to the adoption as a whole rather than to one
	 * participant: it is offered to every participant that is registered when the pending URL is
	 * resolved and to every one that registers while the adoption runs.
	 * </p>
	 *
	 * <p>
	 * A URL is taken up behind the {@link #setPagePath(String) page path}. A URL naming another page
	 * is adopted as the empty route: nothing of it is offered to the display, which returns to the
	 * state without a route and reports the URL it composes then.
	 * </p>
	 *
	 * @param url
	 *        The URL the client displays (without leading slash, with the page path and the query
	 *        string), empty for none.
	 */
	public void adoptUrl(String url) {
		_lastNotifiedUrl = url;
		// A page loaded for the URL shows the title it was loaded with, not necessarily the one the
		// display names: a title of its own is reported with the URL the adoption arrives at, even
		// where that URL is the one the client shows already.
		_lastNotifiedTitle = "";

		String route = routeOf(url);
		int queryStart = route.indexOf(QUERY_START);
		_pendingUrl = queryStart < 0 ? route : route.substring(0, queryStart);
		_pendingQuery = queryStart < 0 ? Map.of() : parseQuery(route.substring(queryStart + 1));
		_holding = false;
		_heldUrl = "";
		_adopting = true;
		_adoptionId++;
		_activationsWithoutProgress = 0;
		_queryOffered = false;
		_resolved = false;
		_asked.clear();
		_postponedContent.clear();
		_activatedWhileAdopting.clear();
		_registeredWhileAdopting.clear();
	}

	/**
	 * Retains the given URL while the display takes up none of it.
	 *
	 * <p>
	 * The display shown is not the application the URL addresses - a login page a visitor is given
	 * in place of the page they asked for - so it can neither reproduce the URL nor describe one of
	 * its own. Holding keeps the address the user asked for: the URL stays the one the client shows
	 * and the one {@link #currentUrl()} answers, no segment of it is offered to a participant, and
	 * nothing the held display contains or does reaches the address bar. What the user asked for is
	 * therefore still there once the application itself is displayed, which is what a page reloaded
	 * under a session of its own does.
	 * </p>
	 *
	 * <p>
	 * The hold lasts until a URL is {@link #adoptUrl(String) adopted}, which is the display becoming
	 * the application again. A URL reaching the manager while the hold lasts - the client navigating
	 * back and forth over the held page - is held in turn, because the display it would be resolved
	 * against is still not the one it names.
	 * </p>
	 *
	 * @param url
	 *        The URL the client displays (without leading slash, with the page path and the query
	 *        string), empty for none.
	 */
	public void holdUrl(String url) {
		String held = url == null ? "" : url;
		_pendingUrl = null;
		_pendingQuery = Map.of();
		_adopting = false;
		_activatedWhileAdopting.clear();
		_registeredWhileAdopting.clear();
		_asked.clear();
		_postponedContent.clear();
		_holding = true;
		_heldUrl = held;
		_lastNotifiedUrl = held;
		_lastNotifiedTitle = "";
	}

	/**
	 * Identifies the adoption of a URL that is in progress.
	 *
	 * <p>
	 * A participant that restores a display of several levels from one URL - the frames of a
	 * drill-down path, for instance, one per level - tells the levels of one adoption from those of
	 * the next by this value: the levels of a URL adopted now replace the ones an earlier URL
	 * established rather than extending them. The value changes with every URL taken up and is
	 * therefore stable exactly for the duration of one adoption.
	 * </p>
	 */
	public long adoptionId() {
		return _adoptionId;
	}

	/**
	 * Whether a URL is being adopted: the display is settling into the URL the client shows, from
	 * {@link #adoptUrl(String)} or {@link #navigateToRoute(String)} until {@link #finishAdoption()}
	 * or {@link #cancelAdoption()}.
	 *
	 * <p>
	 * A participant tells by this a value written into the display by an address - a bookmark, a
	 * typed URL, a move through the browser history - from one the user brought about inside the
	 * display. An address may name a state the display does not offer as an address of its own, and
	 * the display then settles into the nearest state that is one; the address bar is corrected to it
	 * when the adoption finishes.
	 * </p>
	 */
	public boolean isAdopting() {
		return _adopting;
	}

	/**
	 * Resolves the pending URL against the participants the display contains.
	 *
	 * <p>
	 * Called once the display is built, that is, its control tree is attached. The participants are
	 * asked in display order, the order {@link #currentUrl()} composes their segments in, each of them
	 * at most once. An activation changes the display, so the order is read anew after it, and the
	 * resolution goes on behind the participants asked already: a participant the activation brought
	 * into the display is asked at its place, and one it removed is not asked any more. Content the
	 * display creates lazily is created on the way, see {@link #setContentCreator(Predicate)}.
	 * </p>
	 *
	 * <p>
	 * A registered participant the display does not contain - one below a frame a tile stack keeps
	 * covered - is passed over: the URL describes what the user sees, so a route it names belongs to
	 * a participant that is shown.
	 * </p>
	 *
	 * @throws ChannelVetoException
	 *         If the display refuses the URL because it holds unsaved changes the URL would leave.
	 * @throws RuntimeException
	 *         If a participant fails to take up its segment of the URL.
	 */
	public void resolvePending() {
		if (_holding) {
			// Nothing is resolved against a display that is not the application: the held URL
			// describes a page this display is not.
			return;
		}

		boolean suppressBefore = _suppressNotifications;
		_suppressNotifications = true;
		try {
			try {
				readPending();
			} catch (RuntimeException ex) {
				// The display is kept, and is displayed completely.
				_resolved = true;
				try {
					createPostponedContent();
				} catch (RuntimeException inner) {
					ex.addSuppressed(inner);
				}
				throw ex;
			}
			_resolved = true;
			createPostponedContent();
		} finally {
			_suppressNotifications = suppressBefore;
		}
	}

	/**
	 * Offers the pending query and the pending path to the participants of the display.
	 */
	private void readPending() {
		if (!_queryOffered) {
			_queryOffered = true;
			for (RoutingParticipant participant : new ArrayList<>(_participants)) {
				if (_participants.contains(participant)) {
					offerPendingQuery(participant);
				}
			}
		}

		while (!computeUnresolvedSegment().isEmpty()) {
			RoutingParticipant participant = nextToAsk();
			if (participant == null) {
				return;
			}
			_asked.add(participant);
			tryResolvePending(participant);
			if (participant.acceptsRouteSequence() && _activatedWhileAdopting.contains(participant)
				&& _participants.contains(participant)) {
				participant.endRouteSequence();
			}
			// What the participant shows without being named is gone before the URL is read on: the
			// segments left are meant for the display without it, not for what it displays.
			resetIfUnnamed(participant);
		}
	}

	/**
	 * The first participant of the display behind all those asked already, or {@code null} if there is
	 * none. What the display creates lazily in front of it exists then.
	 *
	 * <p>
	 * A participant an activation brought into the display in front of one asked already is not asked:
	 * its segment would stand in front of the ones taken up, so what is left of the URL is meant for
	 * someone behind it.
	 * </p>
	 */
	private RoutingParticipant nextToAsk() {
		while (true) {
			RoutingParticipant next = nextDisplayed();
			if (_contentCreator == null || !_contentCreator.test(next)) {
				return next;
			}
		}
	}

	private RoutingParticipant nextDisplayed() {
		RoutingParticipant next = null;
		for (RoutingParticipant participant : composingParticipants()) {
			if (_asked.contains(participant)) {
				next = null;
			} else if (next == null) {
				next = participant;
			}
		}
		return next;
	}

	/**
	 * Hands the query parameters of the URL being adopted to the given participant.
	 *
	 * <p>
	 * Nothing is reported over it: the value a parameter delivers is part of the state the client
	 * already shows, and the URL the display arrives at is reported once, at the end of the
	 * adoption.
	 * </p>
	 */
	private void offerPendingQuery(RoutingParticipant participant) {
		if (_pendingQuery.isEmpty()) {
			return;
		}
		boolean before = _suppressNotifications;
		_suppressNotifications = true;
		try {
			participant.activateQuery(_pendingQuery);
		} finally {
			_suppressNotifications = before;
		}
	}

	/**
	 * Navigates to the given URL by setting it as pending and {@link #resolvePending() resolving} it
	 * against the display.
	 *
	 * <p>
	 * Begins an adoption, which the caller ends with {@link #finishAdoption()} or, where the display
	 * refused the URL, with {@link #cancelAdoption()}.
	 * </p>
	 *
	 * <p>
	 * The URL is resolved behind the {@link #setPagePath(String) page path}, like an adopted one.
	 * </p>
	 *
	 * @param url
	 *        The target URL (without leading slash, with the page path).
	 */
	public void navigateToRoute(String url) {
		// The browser already displays this URL (it changed by popstate); adopting it is not a
		// navigation of its own. Recording it as the URL the client shows keeps every change the
		// adoption causes - a participant selecting an item, a lazily rendered control registering
		// afterwards - from pushing a history entry that would cancel the back navigation.
		if (_holding) {
			// Still the display that is not the application: the URL the client moved to is retained
			// unresolved, exactly like the one the hold began with.
			holdUrl(url);
			return;
		}
		// The client stays the page it is, and shows the title of the display it moved away from:
		// the title is reported where the display arriving at the URL names another one.
		String titleShown = _lastNotifiedTitle;
		adoptUrl(url);
		_lastNotifiedTitle = titleShown;
		resolvePending();
	}

	/**
	 * Applies a change of the display that navigates.
	 *
	 * <p>
	 * The URL the display composes afterwards becomes a history entry the user can come back from.
	 * Participants appearing and disappearing while the change is applied report nothing of their
	 * own: exchanging one display for another is how a navigation is carried out, not a series of
	 * corrections of the address bar - and a correction arriving first would leave the navigation
	 * with an address bar that already shows its target and thus nothing left to report.
	 * </p>
	 *
	 * <p>
	 * A change applied while a URL is being adopted is no navigation of its own: it is the display
	 * settling into the URL the client already shows - a drill-down path materializing into the frames
	 * a deep link names - and reports nothing, because the display is not complete before the adoption
	 * ends, and {@link #finishAdoption()} reports what it composes then.
	 * </p>
	 *
	 * <p>
	 * The change is applied as a {@link #beginNavigation() navigation} of its own, which ends when the
	 * change returns, normally or with an exception: what the display composes then is reported
	 * either way, because the display shows what the change got to apply.
	 * </p>
	 *
	 * @param displayChange
	 *        The change to apply.
	 */
	public void navigate(Runnable displayChange) {
		Navigation navigation = beginNavigation();
		try {
			displayChange.run();
		} finally {
			navigation.end();
		}
	}

	/**
	 * Applies a change of the display that nobody navigated to.
	 *
	 * <p>
	 * Like {@link #navigate(Runnable)}, but the URL the display composes afterwards replaces the one
	 * the client shows instead of becoming a history entry: the display settles into what it shows by
	 * itself - a sidebar without an open item opens one as soon as the user sees it -, and the back
	 * button leads to the page before. Applied as a step of an open
	 * {@link #beginNavigation() navigation}, the change is reported with that navigation.
	 * </p>
	 *
	 * @param displayChange
	 *        The change to apply.
	 */
	public void settle(Runnable displayChange) {
		Navigation navigation = beginNavigation();
		try {
			displayChange.run();
		} finally {
			navigation.end(true);
		}
	}

	/**
	 * Begins a change of the display that navigates and may take several steps to apply.
	 *
	 * <p>
	 * The same as {@link #navigate(Runnable)}, for a change that does not complete within one call:
	 * displaying an object opens container after container on the way to it, and may wait in between
	 * for the user to decide about unsaved changes. Until the returned navigation
	 * {@link Navigation#end() ends}, no URL change is reported; once it ends, the URL the display
	 * composes then is reported as one history entry - nothing, where the display composes the URL
	 * the client shows already, and a replacement, where only the query changed.
	 * </p>
	 *
	 * <p>
	 * Navigations nest: one begun while another is open - a container exchanging its content as a
	 * step of an object display - reports nothing when it ends, and the outermost one reports what
	 * all of them changed together.
	 * </p>
	 *
	 * <p>
	 * A URL {@link #adoptUrl(String) adopted} while a navigation is open - the user moving back in
	 * the browser history while the navigation waits for an answer - is adopted as if no navigation
	 * were open, except that the participants report nothing of their own on the way:
	 * {@link #finishAdoption()} reports what the display composes then, as a replacement of the URL
	 * the client moved to, including what the open navigation changed up to that point, because the
	 * address bar has to name what is displayed. The navigation stays open; when it ends, what it
	 * changed after the adoption becomes a history entry of its own.
	 * </p>
	 *
	 * @return The navigation, to be {@link Navigation#end() ended} on every way the change completes,
	 *         fails or is given up - an open navigation keeps every later change of the display from
	 *         reaching the address bar.
	 */
	public Navigation beginNavigation() {
		_navigationDepth++;
		return new Navigation();
	}

	/**
	 * Begins a passage: a state of the display that the user is only led through and that is no address
	 * of its own.
	 *
	 * <p>
	 * A passage is a {@link #beginNavigation() navigation} lasting as long as the state is displayed:
	 * the address bar keeps the URL it shows, and the URL the display arrives at becomes the next
	 * history entry. In addition, the passage says how the display is addressed meanwhile: the
	 * {@link #currentUrl() current URL} names the state the given function describes instead of the one
	 * passed through. A page that comes into view during the passage has that URL reported with
	 * {@link Passage#announce()}.
	 * </p>
	 *
	 * @param address
	 *        The segment a participant contributes during the passage in place of its
	 *        {@link RoutingParticipant#activeRouteSegment() active} one, {@code null} for a participant
	 *        the passage does not concern.
	 * @return The passage, to be {@link Navigation#end() ended} when the state is left.
	 */
	public Passage beginPassage(Function<RoutingParticipant, RouteSegment> address) {
		Passage passage = new Passage(address);
		_navigationDepth++;
		_passages.add(passage);
		return passage;
	}

	/**
	 * A state of the display without an address of its own, begun by
	 * {@link RouteManager#beginPassage(Function)}.
	 */
	public final class Passage extends Navigation {

		private final Function<RoutingParticipant, RouteSegment> _address;

		Passage(Function<RoutingParticipant, RouteSegment> address) {
			_address = address;
		}

		/**
		 * Reports the URL of the display during this passage, for a page that comes into view with it:
		 * the address bar still names what was displayed before.
		 *
		 * <p>
		 * Within a navigation - the page is opened by the user - the URL is reported when that navigation
		 * ends, as its history entry. Otherwise it replaces the one shown.
		 * </p>
		 */
		public void announce() {
			if (_navigationDepth > _passages.size()) {
				_announcePassage = true;
			} else if (!_adopting) {
				reportUrl(true);
			}
		}

		/**
		 * {@link #end() Ends} this passage, the URL the display arrives at replacing the one shown: for a
		 * passage whose own address was reported, so that the way back does not lead into it.
		 */
		public void endReplacing() {
			_replaceNext = true;
			end();
		}

		@Override
		void ending() {
			_passages.remove(this);
		}
	}

	/**
	 * A change of the display that navigates, begun by {@link RouteManager#beginNavigation()}.
	 */
	public class Navigation {

		private boolean _ended;

		Navigation() {
			// Created by the manager only.
		}

		/**
		 * Ends this navigation, reporting the URL the display composes now as one history entry if
		 * no other navigation is open any more.
		 *
		 * <p>
		 * Ending a navigation that has ended already does nothing, so that every way a change can end
		 * may end it without knowing whether another one did.
		 * </p>
		 */
		public void end() {
			end(false);
		}

		/**
		 * {@link #end() Ends} this navigation.
		 *
		 * @param settling
		 *        Whether the URL replaces the one the client shows, if this navigation reports it. A
		 *        navigation still open around it reports a history entry nevertheless.
		 */
		final void end(boolean settling) {
			if (_ended) {
				return;
			}
			_ended = true;
			ending();
			_navigationDepth--;
			if (_navigationDepth > _passages.size()) {
				return;
			}
			boolean announce = _announcePassage;
			_announcePassage = false;
			if (_navigationDepth > 0 && !announce) {
				return;
			}
			boolean replace = _replaceNext || settling;
			_replaceNext = false;
			if (_adopting) {
				// The display settles into the URL the client shows; finishAdoption() reports what it
				// composes once it is complete.
				return;
			}
			reportUrl(replace);
		}

		/**
		 * Called when this navigation ends, before the URL is reported.
		 */
		void ending() {
			// Nothing to release.
		}
	}

	/**
	 * Concludes the adoption of the URL the client requested.
	 *
	 * <p>
	 * Called once the display is complete, so that a segment still unresolved is one the display
	 * cannot reproduce - a route that no participant declares, or one naming something that is not
	 * shown. Such a segment is dropped and the address bar is corrected to what the display
	 * composes, because a URL kept beyond the state it describes would be silently lost on the next
	 * reload, or appended to by the next navigation.
	 * </p>
	 *
	 * <p>
	 * A participant that entered the display since {@link #resolvePending()} - with content that comes
	 * into existence only while the page is written - is asked for a segment left before, in display
	 * order as well. A failure of such a participant to take it up is logged: the page is written
	 * already, and the address bar is corrected to what it displays.
	 * </p>
	 *
	 * <p>
	 * Conversely, a participant of the display that shows a route the URL neither activated nor
	 * brought into the display by one of its activations is asked to
	 * {@link RoutingParticipant#resetRoute() return to the state without a route}: a URL naming fewer
	 * segments than the display shows - the way back from a drilled-down path to the view it started
	 * in - activates nothing, and what it leaves out is what the user navigated away from. A
	 * participant asked for a segment is reset when it takes up none, before those behind it are
	 * asked; this method resets the ones the URL ended in front of. A value an earlier URL delivered
	 * for a query parameter this one does not carry is
	 * {@link RoutingParticipant#resetQuery(Map) given up} likewise.
	 * </p>
	 */
	public void finishAdoption() {
		if (_holding) {
			// The display is complete, but it is not the application: it claims no segment of the
			// held URL, and dropping what it leaves unclaimed would throw away the very address the
			// hold keeps.
			return;
		}

		String remaining = computeUnresolvedSegment();
		try {
			resolvePending();
		} catch (RuntimeException ex) {
			Logger.warn("The display does not take up '" + remaining + "' of the URL it was loaded for.", ex,
				RouteManager.class);
		}

		if (_adopting) {
			resetUnnamedQuery(_pendingQuery);
		}
		_pendingUrl = null;
		_pendingQuery = Map.of();
		resetUnnamedRoutes();
		// Reported even while a navigation is open: the client moved to the URL adopted, and the
		// address bar has to name the display that URL arrived at.
		reportUrl(true);
		_adopting = false;
		_activatedWhileAdopting.clear();
		_registeredWhileAdopting.clear();
		_asked.clear();
	}

	/**
	 * Ends the adoption of a URL that was refused, leaving the display as it is.
	 *
	 * <p>
	 * A URL the display declines to take up - a form with unsaved input vetoes leaving it - describes
	 * a state that is not reached, so nothing of it is applied: the segments still pending are
	 * dropped and no participant is asked to
	 * {@link RoutingParticipant#resetRoute() return to the state without a route}, because what the
	 * display shows is what the refusal keeps. Nothing is reported either - the caller tells the
	 * client which URL it is left with, together with the refusal - but that URL is recorded as the
	 * one the client shows, so that reaching it again later is a navigation the client is told about.
	 * </p>
	 *
	 * <p>
	 * Ending the adoption is what makes the user's next navigation a history entry again rather than
	 * a replacement of the address the refusal restored.
	 * </p>
	 *
	 * @see #refuseAdoption()
	 */
	public void cancelAdoption() {
		endRefusedAdoption();
		_lastNotifiedUrl = currentUrl();
	}

	/**
	 * Ends the adoption of a URL that was refused, leaving the display as it is, and reports the URL
	 * of the display kept as a replacement of the refused one.
	 *
	 * <p>
	 * Like {@link #cancelAdoption()}, but for a caller that has no answer of its own to carry the
	 * kept URL to the client - a page loaded for the refused URL into a display that already exists.
	 * The client shows the refused URL, so the kept one replaces it rather than adding a history
	 * entry, and the user's next navigation is a history entry again.
	 * </p>
	 */
	public void refuseAdoption() {
		endRefusedAdoption();
		reportUrl(true);
	}

	private void endRefusedAdoption() {
		// A URL refused before it was read: the display is kept, and is displayed completely.
		_resolved = true;
		createPostponedContent();

		_pendingUrl = null;
		_pendingQuery = Map.of();
		_adopting = false;
		_activatedWhileAdopting.clear();
		_registeredWhileAdopting.clear();
		_asked.clear();
	}

	/**
	 * Has the participants give up what an earlier URL delivered for a query parameter the given
	 * query does not carry.
	 *
	 * <p>
	 * Reported with the URL the adoption arrives at, like {@link #resetUnnamedRoutes()}.
	 * </p>
	 */
	private void resetUnnamedQuery(Map<String, String> query) {
		boolean before = _suppressNotifications;
		_suppressNotifications = true;
		try {
			for (RoutingParticipant participant : new ArrayList<>(_participants)) {
				if (_participants.contains(participant)) {
					participant.resetQuery(query);
				}
			}
		} finally {
			_suppressNotifications = before;
		}
	}

	/**
	 * Resets the participants of the display whose route the adopted URL did not name.
	 *
	 * <p>
	 * Reported as one change, once the resets are through: the intermediate states a reset passes
	 * through - a path shortened frame by frame - are steps of the same adoption, not addresses of
	 * their own.
	 * </p>
	 */
	private void resetUnnamedRoutes() {
		List<RoutingParticipant> displayed = new ArrayList<>(composingParticipants());
		boolean before = _suppressNotifications;
		_suppressNotifications = true;
		try {
			for (RoutingParticipant participant : displayed) {
				resetIfUnnamed(participant);
			}
		} finally {
			_suppressNotifications = before;
		}
	}

	/**
	 * Resets the given participant if it shows a route the adopted URL did not name.
	 */
	private void resetIfUnnamed(RoutingParticipant participant) {
		if (_activatedWhileAdopting.contains(participant) || _registeredWhileAdopting.contains(participant)) {
			return;
		}
		if (!_participants.contains(participant)) {
			// Gone from the display while another participant was activated or reset.
			return;
		}
		RouteSegment segment = participant.activeRouteSegment();
		if (segment == null || segment.path().isEmpty()) {
			return;
		}
		participant.resetRoute();
	}

	/**
	 * Performs a change of the display that no client is told about, because no page displays it.
	 *
	 * <p>
	 * The page of the window was unloaded - closed, or about to be reloaded - and its tree is
	 * detached. The participants leaving the display with it describe no navigation: the URL the
	 * client showed stays the one recorded ({@link #shownUrl()}), which is what a reload of that page
	 * comes back with. Reporting the empty URL the detached display composes would make the reload
	 * look like a move to another page, and would reach the reloaded page as a correction of its
	 * address.
	 * </p>
	 *
	 * @param change
	 *        The change, e.g. the detach of the tree.
	 */
	public void unreported(Runnable change) {
		boolean before = _suppressNotifications;
		_suppressNotifications = true;
		try {
			change.run();
		} finally {
			_suppressNotifications = before;
		}
	}

	/**
	 * The URL the client shows, as far as it was told or reported it.
	 *
	 * <p>
	 * Unlike {@link #currentUrl()}, this does not depend on the display being attached: a page that
	 * is reloaded has its tree detached when the old page unloads, and until the tree is rendered
	 * again it contains no participant and composes no URL. The URL the client shows is still the
	 * one last {@link #adoptUrl(String) adopted}, {@link #holdUrl(String) held}, reported, or
	 * restored when an adoption was {@link #cancelAdoption() cancelled} or
	 * {@link #refuseAdoption() refused}.
	 * </p>
	 *
	 * @return The URL (without leading slash, with the page path and the query string), empty if the
	 *         client was never told one.
	 */
	public String shownUrl() {
		return _lastNotifiedUrl == null ? "" : _lastNotifiedUrl;
	}

	/**
	 * Composes the current URL from the active segments of the participants the display contains.
	 *
	 * <p>
	 * The paths of the segments form the path of the URL, in display order, and the query parameters
	 * of the segments form its query string, in the same order. A parameter several participants
	 * contribute is carried by the last of them, because one URL has one value for a name.
	 * </p>
	 *
	 * <p>
	 * The path starts with the {@link #setPagePath(String) page path}, where one is set, so that the
	 * URL names the page as well as the routes inside it.
	 * </p>
	 *
	 * <p>
	 * A {@link #holdUrl(String) held} URL is answered as it is: the display composing nothing of it
	 * is not the application it addresses, and the address the user asked for is what the client
	 * shows.
	 * </p>
	 *
	 * <p>
	 * During a {@link #beginPassage(Function) passage}, the URL names the state the passage gives as
	 * address, not the one the display passes through.
	 * </p>
	 *
	 * @return The composed URL (without leading slash, with the page path and the query string), or
	 *         empty string if neither a page path is set nor segments are active.
	 *
	 * @see #setDisplayedParticipants(Supplier)
	 */
	public String currentUrl() {
		if (_holding) {
			return _heldUrl;
		}

		StringBuilder sb = new StringBuilder(_pagePath);
		Map<String, String> query = new LinkedHashMap<>();
		for (RoutingParticipant participant : composingParticipants()) {
			RouteSegment segment = addressSegment(participant);
			if (segment == null) {
				continue;
			}
			if (!segment.path().isEmpty()) {
				if (sb.length() > 0) {
					sb.append(PATH_SEPARATOR);
				}
				sb.append(segment.path());
			}
			query.putAll(segment.queryParams());
		}
		appendQuery(sb, query);
		return sb.toString();
	}

	/**
	 * The segment the given participant contributes to the URL: its active one, unless a
	 * {@link #beginPassage(Function) passage} replaces it.
	 */
	private RouteSegment addressSegment(RoutingParticipant participant) {
		for (Passage passage : _passages) {
			RouteSegment segment = passage._address.apply(participant);
			if (segment != null) {
				return segment;
			}
		}
		return participant.activeRouteSegment();
	}

	/**
	 * The part of the given URL behind the {@link #setPagePath(String) page path}: the routes of the
	 * participants and the query string.
	 *
	 * @param url
	 *        A URL as the client shows it, {@code null} for none.
	 * @return The routes and query of the URL, empty for a URL that names another page or none.
	 */
	private String routeOf(String url) {
		if (url == null) {
			return "";
		}
		if (_pagePath.isEmpty()) {
			return url;
		}
		if (!url.startsWith(_pagePath)) {
			return "";
		}
		int end = _pagePath.length();
		if (end == url.length()) {
			return "";
		}
		char next = url.charAt(end);
		if (next == PATH_SEPARATOR) {
			return url.substring(end + 1);
		}
		if (next == QUERY_START) {
			return url.substring(end);
		}
		// A path that merely begins like the page path names another page.
		return "";
	}

	/**
	 * Composes the title of the page the {@link #currentUrl() current URL} names.
	 *
	 * <p>
	 * The page is named by the {@link RoutingParticipant#activeRouteLabel() label} of the innermost
	 * participant of the display that reports one - the last one in display order of the
	 * {@link #setTitlingParticipants(Supplier) participants titling the page} - followed by the
	 * {@link #setApplicationTitle(ResKey) application title}, joined by
	 * {@link I18NConstants#PAGE_TITLE__LABEL_APP}. Without a label, the title is the application
	 * title alone; without an application title, the label alone.
	 * </p>
	 *
	 * <p>
	 * A display {@link #holdUrl(String) holding} a URL is not the application the URL addresses and
	 * names no page of it: its title is the application title.
	 * </p>
	 *
	 * @return The title, resolved in the current locale, empty where neither a label nor an
	 *         application title is given.
	 *
	 * @see #setTitlingParticipants(Supplier)
	 */
	public String currentTitle() {
		ResKey label = _holding ? null : activeLabel();
		ResKey application = _applicationTitle;
		ResKey title;
		if (label == null) {
			if (application == null) {
				return "";
			}
			title = application;
		} else if (application == null) {
			title = label;
		} else {
			title = I18NConstants.PAGE_TITLE__LABEL_APP.fill(label, application);
		}
		return Resources.getInstance().getString(title);
	}

	/**
	 * The label of the innermost participant of the display that reports one, or {@code null} if
	 * none does.
	 */
	private ResKey activeLabel() {
		ResKey result = null;
		for (RoutingParticipant participant : titlingParticipants()) {
			ResKey label = participant.activeRouteLabel();
			if (label != null) {
				result = label;
			}
		}
		return result;
	}

	/**
	 * Sets the title of the application, which follows the label of the displayed page in the
	 * {@link #currentTitle() page title}.
	 *
	 * @param title
	 *        The application title, or {@code null} for a page title that consists of the label
	 *        alone.
	 */
	public void setApplicationTitle(ResKey title) {
		_applicationTitle = title;
	}

	/**
	 * Whether the given segment describes anything the URL carries.
	 */
	private static boolean contributes(RouteSegment segment) {
		return segment != null && (!segment.path().isEmpty() || !segment.queryParams().isEmpty());
	}

	/**
	 * Appends the given query parameters to the given URL, percent-encoded, in the form a URL
	 * {@link #adoptUrl(String) adopted} by a route manager carries them.
	 *
	 * @param url
	 *        The URL without query string, to which the query is appended.
	 * @param query
	 *        The parameters, in the order they appear in the query; empty for none, which appends
	 *        nothing.
	 */
	public static void appendQuery(StringBuilder url, Map<String, String> query) {
		char separator = QUERY_START;
		for (Map.Entry<String, String> parameter : query.entrySet()) {
			url.append(separator);
			url.append(encodeQuery(parameter.getKey()));
			url.append(VALUE_SEPARATOR);
			url.append(encodeQuery(parameter.getValue()));
			separator = PARAM_SEPARATOR;
		}
	}

	/**
	 * The parameters of the given query string, decoded.
	 *
	 * <p>
	 * A parameter whose escapes name no character - a query string typed by hand - keeps the form it
	 * was written in, so that a URL is taken up as far as it can be understood instead of failing as
	 * a whole.
	 * </p>
	 */
	private static Map<String, String> parseQuery(String query) {
		Map<String, String> result = new LinkedHashMap<>();
		int length = query.length();
		int start = 0;
		while (start < length) {
			int end = query.indexOf(PARAM_SEPARATOR, start);
			if (end < 0) {
				end = length;
			}
			String parameter = query.substring(start, end);
			start = end + 1;
			if (parameter.isEmpty()) {
				continue;
			}
			int assignment = parameter.indexOf(VALUE_SEPARATOR);
			String name = assignment < 0 ? parameter : parameter.substring(0, assignment);
			String value = assignment < 0 ? "" : parameter.substring(assignment + 1);
			result.put(decodeQuery(name), decodeQuery(value));
		}
		return result;
	}

	private static String encodeQuery(String value) {
		return URLEncoder.encode(value, StandardCharsets.UTF_8);
	}

	private static String decodeQuery(String value) {
		try {
			return URLDecoder.decode(value, StandardCharsets.UTF_8);
		} catch (IllegalArgumentException ex) {
			return value;
		}
	}

	/**
	 * The path portion of the given URL, without its query string.
	 */
	private static String pathOf(String url) {
		int queryStart = url.indexOf(QUERY_START);
		return queryStart < 0 ? url : url.substring(0, queryStart);
	}

	/**
	 * Sets the handler that is notified when the composed URL changes.
	 *
	 * @param handler
	 *        The handler to receive URL change notifications, or {@code null} to remove the
	 *        handler.
	 */
	public void setUrlChangeHandler(RouteUrlChangeHandler handler) {
		_urlChangeHandler = handler;
	}

	/**
	 * Hands the pending URL to the given participant, as far as the participant takes it up.
	 *
	 * <p>
	 * One route for most participants, and route after route for a participant that
	 * {@link RoutingParticipant#acceptsRouteSequence() displays a chain of them}: what such a
	 * participant took up leaves the pending URL, and the rest is offered to it again. The offering
	 * stops where nothing matches any more, or where the participant is gone from the display over
	 * the route it took up - what the URL names beyond that belongs to whatever appeared instead.
	 * </p>
	 */
	private void tryResolvePending(RoutingParticipant participant) {
		while (true) {
			String segmentToResolve = computeUnresolvedSegment();
			if (segmentToResolve.isEmpty()) {
				return;
			}

			RouteMatch match = firstMatch(participant, segmentToResolve);
			if (match == null) {
				return;
			}

			if (match.remainingPath().length() < segmentToResolve.length()) {
				_activationsWithoutProgress = 0;
			} else if (++_activationsWithoutProgress > MAX_ACTIVATIONS_WITHOUT_PROGRESS) {
				Logger.warn("Giving up on '" + segmentToResolve + "': the display activates route after "
					+ "route without taking up a segment.", RouteManager.class);
				_pendingUrl = null;
				return;
			}

			_pendingUrl = match.remainingPath();
			if (_pendingUrl.isEmpty()) {
				_pendingUrl = null;
			}
			_activatedWhileAdopting.add(participant);
			// Counted, so that a participant registering from inside the activation is recognized as
			// brought into the display by the URL - as opposed to one that registers because the
			// display it belongs to is attached again.
			_activationDepth++;
			try {
				participant.activateRoute(match);
			} finally {
				_activationDepth--;
			}

			if (!participant.acceptsRouteSequence() || !_participants.contains(participant)) {
				return;
			}
		}
	}

	/**
	 * The first route of the given participant that matches the given path and that the participant
	 * {@link RoutingParticipant#acceptsRoute(RouteMatch) accepts}, or {@code null} if none does.
	 */
	private static RouteMatch firstMatch(RoutingParticipant participant, String path) {
		for (RoutePattern pattern : participant.declaredRoutes()) {
			RouteMatch match = pattern.match(path);
			if (match != null && participant.acceptsRoute(match)) {
				return match;
			}
		}
		return null;
	}

	/**
	 * Computes the portion of the pending URL that has not yet been consumed by registered
	 * participants.
	 */
	private String computeUnresolvedSegment() {
		if (_pendingUrl == null) {
			return "";
		}
		return _pendingUrl;
	}

	private void onParticipantRouteChange(RoutingParticipant participant, RouteSegment newSegment) {
		// While a requested URL is being adopted, a segment appearing is the display settling into
		// that URL, not a navigation away from it: a view that a URL leaves unspecified keeps the
		// value it has - the default a table selects, for instance - and the address bar gains that
		// value without an entry the user would have to press back twice to leave.
		notifyUrlChange(_adopting);
	}

	private List<RoutingParticipant> composingParticipants() {
		Supplier<List<RoutingParticipant>> source = _displayedParticipants;
		return source == null ? _participants : registered(source.get());
	}

	private List<RoutingParticipant> titlingParticipants() {
		Supplier<List<RoutingParticipant>> source = _titlingParticipants;
		return source == null ? composingParticipants() : registered(source.get());
	}

	/**
	 * The given participants of the display that are registered, in the given order.
	 *
	 * <p>
	 * A participant that has unregistered is detached and has left the display, even where the
	 * display still reaches it: a container may detach what it drops before it removes it from its
	 * state.
	 * </p>
	 */
	private List<RoutingParticipant> registered(List<RoutingParticipant> displayed) {
		List<RoutingParticipant> result = new ArrayList<>(displayed.size());
		for (RoutingParticipant participant : displayed) {
			if (_participants.contains(participant)) {
				result.add(participant);
			}
		}
		return result;
	}

	private void notifyUrlChange(boolean replace) {
		if (_navigationDepth > 0) {
			// Part of a navigation that reports the URL the display arrives at once it ends.
			return;
		}
		reportUrl(replace);
	}

	/**
	 * Tells the client the URL the display composes, unless it shows that URL already.
	 */
	private void reportUrl(boolean replace) {
		if (_suppressNotifications) {
			return;
		}
		if (_holding) {
			// A display that is not the application has no address to report: correcting the address
			// bar to what it shows is exactly the loss of the requested URL the hold prevents.
			return;
		}
		String url = currentUrl();
		// Without a client to tell, there is no page in a browser tab to name.
		String title = _urlChangeHandler == null ? "" : currentTitle();
		if (url.equals(_lastNotifiedUrl) && title.equals(_lastNotifiedTitle)) {
			// The client already shows this URL under this title - notifying again would either
			// pollute the history or repeat a replacement that changes nothing.
			return;
		}
		// A change of the query alone refines what the page shows - a filter the user narrows, a
		// sorting they pick - and stays on that page: the address bar has to name what is shown, but
		// the back button belongs to the page the user came from, not to the term they typed before
		// the current one. A change of the title alone renames the page the user is on, and stays
		// on it all the more.
		boolean samePage = _lastNotifiedUrl != null && pathOf(url).equals(pathOf(_lastNotifiedUrl));
		_lastNotifiedUrl = url;
		_lastNotifiedTitle = title;
		if (_urlChangeHandler != null) {
			_urlChangeHandler.onUrlChange(url, title, replace || samePage);
		}
	}
}
