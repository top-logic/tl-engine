/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.window;

import java.util.Locale;
import java.util.TimeZone;

import junit.framework.TestCase;

import com.top_logic.basic.SubSessionContext;
import com.top_logic.basic.ThreadSafeSubSessionContext;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.control.ReactControl;

/**
 * Tests that a window whose user has changed the regional settings is built anew only once nothing
 * {@link RebuildHold holds} it any more, and only if its settings differ.
 */
public class TestRebuildHold extends TestCase {

	private static final RegionalSettings ENGLISH =
		new RegionalSettings(Locale.UK, TimeZone.getTimeZone("Europe/London"));

	private static final RegionalSettings GERMAN =
		new RegionalSettings(Locale.GERMANY, TimeZone.getTimeZone("Europe/Berlin"));

	private static final String WINDOW = "vWindow";

	private ReactWindowRegistry _registry;

	private WindowEntry _window;

	private SubSessionContext _subSession;

	private int _reloads;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_registry = new ReactWindowRegistry("test");
		_window = _registry.getOrCreateWindow(WINDOW);
		_subSession = new ThreadSafeSubSessionContext();
		ENGLISH.applyTo(_subSession);
	}

	/** Without a job, the window takes the settings at once. */
	public void testWithoutHold() {
		demand(GERMAN);

		assertEquals(GERMAN, displayed());
		assertEquals(1, _reloads);
		assertTrue(_window.isRebuildRequested());
		assertFalse(_window.isRebuildHeld());
	}

	/** A window displaying the settings already is left alone. */
	public void testUnchangedSettings() {
		demand(ENGLISH);

		assertEquals(0, _reloads);
		assertFalse(_window.isRebuildRequested());
	}

	/** Each of the settings alone is a reason to build the window anew. */
	public void testEachSettingCounts() {
		demand(new RegionalSettings(Locale.US, ENGLISH.timeZone()));
		assertEquals("The country decides on the formats.", 1, _reloads);

		displayTree();
		demand(new RegionalSettings(Locale.US, GERMAN.timeZone()));
		assertEquals("The time zone.", 2, _reloads);
	}

	/** The window keeps its settings and is not told to reload before the last hold is released. */
	public void testWaitsForLastHold() {
		RebuildHold first = _registry.holdRebuild(WINDOW);
		RebuildHold second = _registry.holdRebuild(WINDOW);

		demand(GERMAN);
		assertEquals("The running work goes on in the language of the page.", ENGLISH, displayed());
		assertEquals(0, _reloads);
		assertTrue(_registry.isRebuildHeld(WINDOW));

		first.release();
		first.release();
		assertEquals("The other job is still shown.", 0, _reloads);

		second.release();
		assertEquals(1, _reloads);
		assertEquals(GERMAN, displayed());
		assertFalse(_registry.isRebuildHeld(WINDOW));
	}

	/** Holds without a change of the settings do not reload the window. */
	public void testReleaseWithoutChange() {
		_registry.holdRebuild(WINDOW).release();

		assertEquals(0, _reloads);
	}

	/** The settings demanded last are the ones the window takes. */
	public void testLastSettingsWin() {
		RebuildHold hold = _registry.holdRebuild(WINDOW);
		demand(GERMAN);
		RegionalSettings american = new RegionalSettings(Locale.US, ENGLISH.timeZone());
		demand(american);

		hold.release();

		assertEquals(1, _reloads);
		assertEquals(american, displayed());
	}

	/** Going back to the settings the window displays ends the waiting without a reload. */
	public void testChangedBack() {
		RebuildHold hold = _registry.holdRebuild(WINDOW);
		demand(GERMAN);
		demand(ENGLISH);
		assertFalse(_window.isRebuildRequested());

		hold.release();

		assertEquals(0, _reloads);
		assertEquals(ENGLISH, displayed());
	}

	/** Once the work has ended, a reload by the user no longer keeps the page. */
	public void testWorkEnded() {
		RebuildHold hold = _registry.holdRebuild(WINDOW);
		assertFalse("Nothing to build anew.", _window.isWorkRunning());
		demand(GERMAN);
		assertTrue(_window.isWorkRunning());

		hold.workEnded();
		assertFalse(_window.isWorkRunning());
		assertTrue("Its message is still shown.", _window.isRebuildHeld());

		_window.beginRebuild();
		hold.release();
		assertEquals("The page being built is not loaded a second time.", 0, _reloads);
	}

	/** A page rendered again while the work runs is built anew after it. */
	public void testPostponed() {
		demand(GERMAN);
		RebuildHold hold = _registry.holdRebuild(WINDOW);
		_window.postponeRebuild();

		hold.release();

		assertEquals(2, _reloads);
	}

	/** What the page was built from is gone: no work keeps it. */
	public void testDiscardingRebuildIsNotHeld() {
		_registry.holdRebuild(WINDOW);
		demand(GERMAN);
		_window.requestRebuild();

		assertFalse(_window.isRebuildHeld());
		assertFalse(_window.isWorkRunning());
	}

	/** Work in a window that is closed with its opener keeps the opener as well. */
	public void testOpenerWaits() {
		String panel = _registry.openWindow(
			new DefaultReactContext("", WINDOW, _registry.getOrCreateQueue(WINDOW), _registry),
			(context, model) -> new ReactControl(context, null, "Demo"), null,
			new WindowOptions().setCloseWithOpener(true));

		RebuildHold hold = _registry.holdRebuild(panel);
		demand(GERMAN);
		assertEquals(0, _reloads);
		assertTrue("The panel goes away with the page of the opener.", _registry.isRebuildHeld(panel));

		hold.release();
		assertEquals(1, _reloads);
	}

	/** A window whose rebuild fails to start does not keep the page it came from waiting. */
	public void testReleaseReachesEachWindow() {
		String panel = _registry.openWindow(
			new DefaultReactContext("", WINDOW, _registry.getOrCreateQueue(WINDOW), _registry),
			(context, model) -> new ReactControl(context, null, "Demo"), null,
			new WindowOptions().setCloseWithOpener(true));
		RebuildHold hold = _registry.holdRebuild(panel);
		SubSessionContext panelSession = new ThreadSafeSubSessionContext();
		ENGLISH.applyTo(panelSession);
		IllegalStateException failure = new IllegalStateException("Failure provoked by the test.");
		_registry.getWindow(panel).requestSettings(panelSession, GERMAN, () -> {
			throw failure;
		});
		demand(GERMAN);

		try {
			hold.release();
			fail("The failure is reported.");
		} catch (IllegalStateException ex) {
			assertSame(failure, ex);
		}

		assertEquals("The opener is told to reload.", 1, _reloads);
		assertFalse(_window.isRebuildHeld());
	}

	/** A window that goes its own way does not keep the one it was opened from. */
	public void testOpenerOfIndependentWindow() {
		String other = _registry.openWindow(
			new DefaultReactContext("", WINDOW, _registry.getOrCreateQueue(WINDOW), _registry),
			(context, model) -> new ReactControl(context, null, "Demo"), null, new WindowOptions());

		_registry.holdRebuild(other);
		demand(GERMAN);

		assertEquals(1, _reloads);
	}

	private void demand(RegionalSettings settings) {
		_window.requestSettings(_subSession, settings, () -> _reloads++);
	}

	private RegionalSettings displayed() {
		return RegionalSettings.of(_subSession);
	}

	private void displayTree() {
		_window.setRootControl(new ReactControl(
			new DefaultReactContext("", WINDOW, _window.getQueue(), _registry), null, "Demo"));
	}

}
