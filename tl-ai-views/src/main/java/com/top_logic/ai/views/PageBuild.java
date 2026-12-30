/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.views;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.top_logic.ai.views.ViewCheck.Finding;
import com.top_logic.basic.ConfigurationError;
import com.top_logic.basic.Logger;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.Location;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.button.CommandModel;
import com.top_logic.layout.react.control.overlay.ContextMenuOpener;
import com.top_logic.layout.react.control.overlay.ReactMenuControl.MenuEntry;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.ViewBuildObserver;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.ViewElement;
import com.top_logic.layout.view.ViewLoader;
import com.top_logic.layout.view.channel.ChannelRef;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.channel.WindowChannels;
import com.top_logic.layout.view.command.CommandScope;
import com.top_logic.layout.view.command.GenericViewCommand;
import com.top_logic.layout.view.command.ViewCommandModel;
import com.top_logic.util.error.ErrorReporting;

/**
 * Builds, attaches and renders a page nobody sees, with all its tabs, navigation items, sections
 * and popovers, and collects what fails on the way.
 *
 * <p>
 * Content the page withholds - for want of an object the access check or the condition of the content
 * asks for - is built, too, to see where the page shows a view. It may rely on that object, so what
 * fails there is kept apart, see {@link #withheldFindings()}.
 * </p>
 */
final class PageBuild implements ViewBuildObserver {

	/** The place of a problem in a view file, however the file was reached. */
	private static final Pattern VIEW_LOCATION =
		Pattern.compile("(" + ViewLoader.VIEW_BASE_PATH + "[^\\s%]+\\.view\\.xml)\\S* line \\d+");

	/** Name of {@link ViewContext#resolveChannel(ChannelRef)}. */
	private static final String RESOLVE_CHANNEL = "resolveChannel";

	private final CheckedViews.Page _page;

	private final CheckedViews _views;

	private final String _watched;

	/** What is wrong: a view shown at several places fails at each of them in the same way. */
	private final Set<Finding> _findings = new LinkedHashSet<>();

	/**
	 * The messages of what fails outside of any {@link #_shown place} of the watched view, or for the
	 * page as a whole, when it is attached or rendered.
	 */
	private final Set<String> _pageFailures = new HashSet<>();

	/** What is wrong with the content the page withholds. */
	private final Set<Finding> _withheldFindings = new LinkedHashSet<>();

	/** The findings whose cause is the text of a view, see {@link #textFindings()}. */
	private final Set<Finding> _textFindings = new HashSet<>();

	/** Whether withheld content is being built. */
	private boolean _withheld;

	/** The places the watched view is shown at. */
	private final List<Shown> _shown = new ArrayList<>();

	/** The units announced by the content being built. */
	private List<Unit> _announced = new ArrayList<>();

	/** The unit whose content is being built, <code>null</code> for the page itself. */
	private Unit _current;

	/**
	 * Creates a {@link PageBuild}.
	 *
	 * @param page
	 *        The page to build.
	 * @param views
	 *        The views the page shows.
	 * @param watched
	 *        The full path of a view to tell apart the places of, see {@link #findingsOfWatched(Set, boolean)},
	 *        <code>null</code> for none.
	 */
	PageBuild(CheckedViews.Page page, CheckedViews views, String watched) {
		_page = page;
		_views = views;
		_watched = watched;
	}

	/** Everything wrong with what the page displays. */
	Set<Finding> findings() {
		return _findings;
	}

	/**
	 * What is wrong with the content the page withholds, when it is built without the object it is
	 * meant for.
	 */
	Set<Finding> withheldFindings() {
		return _withheldFindings;
	}

	/**
	 * What is wrong with the text of a view, whatever values its channels have: its configuration, an
	 * unknown command or channel.
	 */
	Set<Finding> textFindings() {
		return _textFindings;
	}

	/** Whether the page shows the watched view, also in content it withholds. */
	boolean showsWatched() {
		return !_shown.isEmpty();
	}

	/**
	 * What is wrong with the watched view at each place the page shows it, also in content the page
	 * withholds.
	 *
	 * @param alone
	 *        What is wrong with the view on its own. What causes a failure of the page as a whole is
	 *        unknown; one the view has on its own counts for each of its places.
	 * @param withheld
	 *        Whether to return what is wrong with the content the watched view itself withholds,
	 *        instead of what it displays.
	 */
	List<Set<Finding>> findingsOfWatched(Set<Finding> alone, boolean withheld) {
		List<Set<Finding>> result = new ArrayList<>();
		for (Shown shown : _shown) {
			Set<Finding> findings = new LinkedHashSet<>(withheld ? shown._withheldFindings : shown._findings);
			alone.stream()
				.filter(finding -> _pageFailures.contains(finding.message()))
				.forEach(findings::add);
			result.add(findings);
		}
		return result;
	}

	void run() {
		boolean complete = _page.complete();
		buildAll(() -> {
			ViewContext context = new DefaultViewContext(new HeadlessContext(), _page.resource())
				.withScope(ViewBuildObserver.class, this)
				.withScope(Shown.class, new Shown(_page.resource(), null))
				.withScope(WindowChannels.class, WindowChannels.undisplayed(
					name -> complete ? null : new DefaultViewChannel(name)));
			if (!complete) {
				context = context.withScope(CommandScope.class, new EmbeddingCommands(context));
			}
			return (ReactControl) context.createControl(_page.element());
		});
	}

	/**
	 * Builds the given content and, while it is alive, the units it announces.
	 */
	private void buildAll(Supplier<ReactControl> content) {
		List<Unit> outer = _announced;
		_announced = new ArrayList<>();
		ReactControl control = build(content);
		List<Unit> units = _announced;
		for (Unit unit : units) {
			if (!unit._built) {
				if (unit._isWithheld) {
					buildWithheld(unit);
				} else {
					buildAll(unit);
				}
			}
		}
		_announced = outer;
		dispose(control);
	}

	private void buildWithheld(Unit unit) {
		Shown place = unit._place;
		boolean pageBefore = _withheld;
		boolean placeBefore = place != null && place._withheld;
		_withheld = true;
		if (place != null) {
			place._withheld = true;
		}
		buildAll(unit);
		_withheld = pageBefore;
		if (place != null) {
			place._withheld = placeBefore;
		}
	}

	private ReactControl build(Supplier<ReactControl> content) {
		ReactControl control = null;
		try {
			control = content.get();
			control.attach();
			control.stateAsJSON();
		} catch (RuntimeException | LinkageError | AssertionError ex) {
			Unit unit = content instanceof Unit built ? built : null;
			Finding finding = report(null, unit, ex);
			if (finding != null) {
				if (unit != null && unit._place != null) {
					unit._place.add(finding);
				} else {
					_pageFailures.add(finding.message());
				}
			}
		}
		return control;
	}

	private static void dispose(ReactControl control) {
		if (control == null) {
			return;
		}
		try {
			control.detach();
			control.cleanupTree();
		} catch (RuntimeException ex) {
			// Only a throw-away tree.
		}
	}

	@Override
	public Supplier<ReactControl> deferred(ViewContext context, Location location, Supplier<ReactControl> content) {
		Unit unit = new Unit(location, content, _current, watchedPlace(context), false);
		if (!unit.isRepeated()) {
			_announced.add(unit);
		}
		return unit;
	}

	@Override
	public void withheld(ViewContext context, Supplier<ReactControl> content) {
		if (!context.getScope(Shown.class).isRepeated()) {
			_announced.add(new Unit(null, content, _current, watchedPlace(context), true));
		}
	}

	/** The place of the watched view the given context lies in, <code>null</code> if in none. */
	private Shown watchedPlace(ViewContext context) {
		Shown shown = context.getScope(Shown.class);
		while (shown != null && !(shown._outer != null && shown._view.equals(_watched))) {
			shown = shown._outer;
		}
		return shown;
	}

	@Override
	public ViewElement provideView(String viewPath) throws ConfigurationException {
		return _views.view(viewPath);
	}

	@Override
	public ViewContext enterView(ViewContext context, String viewPath) {
		Shown shown = new Shown(viewPath, context.getScope(Shown.class));
		if (viewPath.equals(_watched)) {
			_shown.add(shown);
		}
		return context.withScope(Shown.class, shown);
	}

	@Override
	public void unitFailed(ViewContext context, String viewPath, Throwable problem) {
		if (!isDefect(problem)) {
			return;
		}
		Finding finding = report(viewPath, _current, problem);
		Shown shown = watchedPlace(context);
		if (finding != null && shown != null) {
			shown.add(finding);
		}
	}

	/**
	 * Whether the failure of a unit is a defect of the view. A problem the user is told about -
	 * a script reading a value the user must not read, say - is none, unless the
	 * configuration of the view is the problem.
	 */
	private static boolean isDefect(Throwable problem) {
		return isTextProblem(problem) || ErrorReporting.isInternalError(problem);
	}

	/** Whether the text of a view is the problem, not the values it is built with. */
	private static boolean isTextProblem(Throwable problem) {
		for (Throwable t = problem; t != null; t = t.getCause() == t ? null : t.getCause()) {
			if (t instanceof ConfigurationError || t instanceof ConfigurationException || isUnknownChannel(t)) {
				return true;
			}
		}
		return false;
	}

	/** Whether {@link ViewContext#resolveChannel(ChannelRef)} found no such channel. */
	private static boolean isUnknownChannel(Throwable problem) {
		StackTraceElement[] trace = problem.getStackTrace();
		return problem instanceof IllegalArgumentException && trace.length > 0
			&& RESOLVE_CHANNEL.equals(trace[0].getMethodName());
	}

	/**
	 * @return What is reported, <code>null</code> for a failure reported otherwise.
	 */
	private Finding report(String viewPath, Unit unit, Throwable problem) {
		String message = ViewCheck.message(problem);
		String failing = viewOf(message, viewPath != null ? viewPath : _page.resource());
		Logger.info("Rendering " + ViewFiles.relative(_page.resource()) + " failed in " + failing + ": " + message,
			PageBuild.class);
		if (_views.isUnusable(failing)) {
			// Reported for the text of that view already.
			return null;
		}
		int line = ViewCheck.lineOf(message);
		if (line == 0 && unit != null && failing.equals(viewOf(String.valueOf(unit._location), null))) {
			line = unit._location.getLine();
		}
		Finding finding = new Finding(ViewFiles.relative(failing), Math.max(line, 0),
			"The page fails when it opens: " + ViewCheck.clean(message));
		(_withheld ? _withheldFindings : _findings).add(finding);
		if (isTextProblem(problem)) {
			_textFindings.add(finding);
		}
		return finding;
	}

	/** The last view file the given text names the place of, the given default if it names none. */
	private static String viewOf(String text, String defaultView) {
		Matcher matcher = VIEW_LOCATION.matcher(text);
		String result = defaultView;
		while (matcher.find()) {
			result = matcher.group(1);
		}
		return result;
	}

	/**
	 * The content of a tab or another unit the page builds on demand.
	 */
	private final class Unit implements Supplier<ReactControl> {

		final Location _location;

		private final Supplier<ReactControl> _content;

		private final Unit _parent;

		/** The place of the watched view the unit lies in, <code>null</code> if in none. */
		final Shown _place;

		/** Whether the page does not display the content. */
		final boolean _isWithheld;

		boolean _built;

		Unit(Location location, Supplier<ReactControl> content, Unit parent, Shown place, boolean withheld) {
			_location = location;
			_content = content;
			_parent = parent;
			_place = place;
			_isWithheld = withheld;
		}

		/**
		 * Whether this unit lies within its own content, since a view shows itself in it.
		 */
		boolean isRepeated() {
			String place = String.valueOf(_location);
			for (Unit unit = _parent; unit != null; unit = unit._parent) {
				if (place.equals(String.valueOf(unit._location))) {
					return true;
				}
			}
			return false;
		}

		@Override
		public ReactControl get() {
			_built = true;
			Unit before = _current;
			_current = this;
			try {
				return _content.get();
			} finally {
				_current = before;
			}
		}
	}

	/** A place a view is shown at. */
	private static final class Shown {

		final String _view;

		/** The place of the view around this one, <code>null</code> for the page itself. */
		final Shown _outer;

		/** What is wrong with what the view displays here. */
		final Set<Finding> _findings = new LinkedHashSet<>();

		/** What is wrong with the content the view withholds here. */
		final Set<Finding> _withheldFindings = new LinkedHashSet<>();

		/** Whether content the view withholds here is being built. */
		boolean _withheld;

		Shown(String view, Shown outer) {
			_view = view;
			_outer = outer;
		}

		void add(Finding finding) {
			(_withheld ? _withheldFindings : _findings).add(finding);
		}

		/** Whether the view is shown within itself. */
		boolean isRepeated() {
			for (Shown outer = _outer; outer != null; outer = outer._outer) {
				if (_view.equals(outer._view)) {
					return true;
				}
			}
			return false;
		}
	}

	/**
	 * A window for a page nobody sees: what the view servlet's window frame provides, without a
	 * browser behind it. An app bar's menu needs the frame's context-menu opener to be built at all.
	 */
	private static final class HeadlessContext extends DefaultReactContext {

		private final ContextMenuOpener _menus = new ContextMenuOpener(new ContextMenuOpener.MenuRenderer() {
			@Override
			public void show(int x, int y, List<MenuEntry> items, Consumer<String> selectHandler,
					Runnable closeHandler) {
				// Nobody sees the page.
			}

			@Override
			public void hide() {
				// Nobody sees the page.
			}
		});

		HeadlessContext() {
			super("", "view-check", new SSEUpdateQueue(), new ReactWindowRegistry("view-check"));
		}

		@Override
		public ContextMenuOpener getContextMenuOpener() {
			return _menus;
		}
	}

	/**
	 * Stands for the commands of the view embedding the checked one, which are unknown: it has a
	 * command of every name, so that a reference to one is no problem of the checked view and does not
	 * keep what follows it from being checked.
	 */
	private static final class EmbeddingCommands extends CommandScope {

		private final ViewContext _context;

		EmbeddingCommands(ViewContext context) {
			super(List.of());
			_context = context;
		}

		@Override
		public CommandModel resolveCommand(String name) {
			GenericViewCommand.Config config = TypedConfiguration.newConfigItem(GenericViewCommand.Config.class);
			return ViewCommandModel.forCommand(_context,
				SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY.getInstance(config), config);
		}
	}
}
