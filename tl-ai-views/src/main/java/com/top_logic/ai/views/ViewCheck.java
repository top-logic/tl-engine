/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.views;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import com.top_logic.ai.views.source.ViewSource;
import com.top_logic.basic.BufferingProtocol;
import com.top_logic.basic.ConfigurationError;
import com.top_logic.basic.Logger;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.Location;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.constraint.check.ConstraintChecker;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.button.CommandModel;
import com.top_logic.layout.react.control.overlay.ContextMenuOpener;
import com.top_logic.layout.react.control.overlay.ReactMenuControl.MenuEntry;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewBuildObserver;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.ViewElement;
import com.top_logic.layout.view.ViewLoader;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.channel.WindowChannels;
import com.top_logic.layout.view.command.CommandScope;
import com.top_logic.layout.view.command.GenericViewCommand;
import com.top_logic.layout.view.command.ViewCommandModel;
import com.top_logic.layout.view.element.AppShellElement;
import com.top_logic.layout.view.element.FullPageElement;
import com.top_logic.layout.view.element.WindowElement;
import com.top_logic.util.error.ErrorReporting;

/**
 * Whether a view text works, asked before it is written.
 *
 * <p>
 * The view is read by the engine's own reader with every overlay of the other modules, so a
 * constraint the engine enforces is reported, not restated here; then instantiated, which compiles
 * its TL-Script against the model; then built, attached and rendered once headlessly with the real
 * data, which finds what only shows when the page opens: a channel nobody declared, a view
 * reference that leads nowhere, a script failing on the data.
 * </p>
 *
 * <p>
 * Everything the page can show without a decision of the user is built with it: the views it
 * references, and every tab, navigation item, section and popover, displayed or not. A failure
 * that only replaces such a part by a placeholder is found in the view file it stands in.
 * </p>
 *
 * <p>
 * A reference to a command or a window channel that is not there is a problem only where nothing can
 * surround the view: another view embedding the checked one may declare it. The window channels of the
 * browser window the check is asked from stay untouched.
 * </p>
 */
public final class ViewCheck {

	private static final Pattern LINE = Pattern.compile("line (\\d+)", Pattern.CASE_INSENSITIVE);

	private static final Pattern LOCATION = Pattern.compile("\\S+ line \\d+ column \\d+: ");

	private static final Pattern LOCATION_SUFFIX = Pattern.compile(" at \\S+ line \\d+ column \\d+\\.?");

	/** The place of a problem in a view file, however the file was reached. */
	private static final Pattern VIEW_LOCATION =
		Pattern.compile("(" + ViewLoader.VIEW_BASE_PATH + "[^\\s%]+\\.view\\.xml)\\S* line \\d+");

	private ViewCheck() {
		// Static utility.
	}

	/**
	 * A problem that keeps a view from working.
	 *
	 * @param view
	 *        The view, relative to the views directory.
	 * @param line
	 *        The line in the checked text, 0 when unknown.
	 * @param message
	 *        What is wrong, in the engine's words.
	 */
	public record Finding(String view, int line, String message) {
		@Override
		public String toString() {
			return view + (line > 0 ? ":" + line : "") + ": " + message;
		}
	}

	/**
	 * Checks views as they would be after a change.
	 *
	 * @param candidates
	 *        Resource path to the new text; <code>null</code> for a view the change deletes.
	 * @return What is wrong; empty when every view works.
	 */
	public static List<Finding> check(Map<String, String> candidates) {
		List<Finding> findings = new ArrayList<>();
		for (Map.Entry<String, String> entry : candidates.entrySet()) {
			if (entry.getValue() != null) {
				check(entry.getKey(), entry.getValue(), candidates.keySet(), findings);
			}
		}
		return findings;
	}

	/**
	 * Checks what a change breaks: everything wrong in the changed views, and in the views they show
	 * what was not wrong there before.
	 *
	 * @param before
	 *        Resource path to the text before the change; <code>null</code> for a view it creates.
	 * @param after
	 *        Resource path to the new text; <code>null</code> for a view it deletes.
	 * @return What is wrong; empty when the change can be written.
	 */
	public static List<Finding> checkChange(Map<String, String> before, Map<String, String> after) {
		Set<String> changed = after.keySet().stream().map(ViewFiles::relative).collect(Collectors.toSet());
		List<Finding> findings = check(after);
		if (changed.containsAll(findings.stream().map(Finding::view).toList())) {
			return findings;
		}
		Set<Finding> known = new HashSet<>(check(before));
		return findings.stream()
			.filter(finding -> changed.contains(finding.view()) || !known.contains(finding))
			.toList();
	}

	/**
	 * Checks one view as it would be with the given text.
	 */
	public static List<Finding> check(String resource, String text) {
		return check(Collections.singletonMap(resource, text));
	}

	private static void check(String resource, String text, Set<String> together, List<Finding> findings) {
		String view = ViewFiles.relative(resource);
		try {
			ViewSource.parse(text);
		} catch (IllegalArgumentException ex) {
			findings.add(new Finding(view, lineOf(ex.getMessage()), ex.getMessage()));
			return;
		}

		// Read as ViewLoader.parseConfig reads, but into a protocol that keeps every error: the
		// loader stops at the first, and a model repairs a view faster when it learns all of them.
		BufferingProtocol log = new BufferingProtocol();
		DefaultInstantiationContext context = new DefaultInstantiationContext(log);
		ViewElement.Config config = null;
		try {
			ConfigurationReader reader = new ConfigurationReader(context,
				Collections.singletonMap("view", TypedConfiguration.getConfigurationDescriptor(ViewElement.Config.class)));
			reader.setSources(ViewFiles.sourcesWith(resource, text));
			config = (ViewElement.Config) reader.read();
			if (config != null) {
				new ConstraintChecker().check(context, config);
			}
		} catch (Exception ex) {
			log.error(message(ex));
		}
		if (addErrors(view, log, findings) || config == null) {
			return;
		}

		UIElement element = null;
		try {
			element = new DefaultInstantiationContext(log).getInstance(config);
		} catch (RuntimeException ex) {
			log.error(message(ex));
		}
		if (addErrors(view, log, findings) || element == null) {
			return;
		}

		new PageBuild(resource, together, findings).run(element, isComplete(config));
	}

	/**
	 * Builds, attaches and renders a page nobody sees, with all its tabs, navigation items, sections
	 * and popovers, and collects what fails on the way.
	 */
	private static final class PageBuild implements ViewBuildObserver {

		private final String _resource;

		private final Set<String> _together;

		private final List<Finding> _findings;

		/** The failures collected already: a view shown at several places fails at each of them. */
		private final Set<Finding> _reported = new HashSet<>();

		/** The units announced by the content being built. */
		private List<Unit> _announced = new ArrayList<>();

		/** The unit whose content is being built, <code>null</code> for the page itself. */
		private Unit _current;

		PageBuild(String resource, Set<String> together, List<Finding> findings) {
			_resource = resource;
			_together = together;
			_findings = findings;
		}

		void run(UIElement element, boolean complete) {
			buildAll(() -> {
				ViewContext context = new DefaultViewContext(new HeadlessContext(), _resource)
					.withScope(ViewBuildObserver.class, this)
					.withScope(WindowChannels.class, WindowChannels.undisplayed(
						name -> complete ? null : new DefaultViewChannel(name)));
				if (!complete) {
					context = context.withScope(CommandScope.class, new EmbeddingCommands(context));
				}
				return (ReactControl) context.createControl(element);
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
					buildAll(unit);
				}
			}
			_announced = outer;
			dispose(control);
		}

		private ReactControl build(Supplier<ReactControl> content) {
			ReactControl control = null;
			try {
				control = content.get();
				control.attach();
				control.stateAsJSON();
			} catch (RuntimeException | LinkageError | AssertionError ex) {
				report(null, content instanceof Unit unit ? unit : null, ex);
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
		public Supplier<ReactControl> deferred(Location location, Supplier<ReactControl> content) {
			Unit unit = new Unit(location, content, _current);
			if (!unit.isRepeated()) {
				_announced.add(unit);
			}
			return unit;
		}

		@Override
		public void unitFailed(String viewPath, Throwable problem) {
			if (isDefect(problem)) {
				report(viewPath, _current, problem);
			}
		}

		/**
		 * Whether the failure of a unit is a defect of the view. A problem the user is told about -
		 * a script reading a value the user must not read, say - is none, unless the
		 * configuration of the view is the problem.
		 */
		private static boolean isDefect(Throwable problem) {
			for (Throwable t = problem; t != null; t = t.getCause() == t ? null : t.getCause()) {
				if (t instanceof ConfigurationError || t instanceof ConfigurationException) {
					return true;
				}
			}
			return ErrorReporting.isInternalError(problem);
		}

		private void report(String viewPath, Unit unit, Throwable problem) {
			String message = message(problem);
			String failing = viewOf(message, viewPath != null ? viewPath : _resource);
			Logger.info("Rendering " + ViewFiles.relative(_resource) + " failed in " + failing + ": " + message,
				ViewCheck.class);
			if (_together.stream().anyMatch(other -> !other.equals(_resource)
				&& (other.equals(failing) || message.contains(ViewFiles.relative(other))))) {
				// It shows another view of the same change, which is only written with it.
				return;
			}
			int line = lineOf(message);
			if (line == 0 && unit != null && failing.equals(viewOf(String.valueOf(unit._location), null))) {
				line = unit._location.getLine();
			}
			Finding finding = new Finding(ViewFiles.relative(failing), Math.max(line, 0),
				"The page fails when it opens: " + clean(message));
			if (_reported.add(finding)) {
				_findings.add(finding);
			}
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

			boolean _built;

			Unit(Location location, Supplier<ReactControl> content, Unit parent) {
				_location = location;
				_content = content;
				_parent = parent;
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
	 * Whether nothing surrounds the given view where it is displayed: the shell of an application, a
	 * page filling the window, or a dialog. Any other view may be embedded in another one.
	 */
	private static boolean isComplete(ViewElement.Config view) {
		return view.getContent() instanceof AppShellElement.Config
			|| view.getContent() instanceof FullPageElement.Config
			|| view.getContent() instanceof WindowElement.Config;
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

	private static boolean addErrors(String view, BufferingProtocol log, List<Finding> findings) {
		Set<String> reported = new HashSet<>();
		for (String error : log.getErrors()) {
			// The reader reports an error, then again as part of its summary "Errors in context: ...".
			String message = clean(error).replaceFirst("^Errors in context: ", "");
			if (reported.add(message)) {
				findings.add(new Finding(view, lineOf(error), message));
			}
		}
		return log.hasErrors();
	}

	private static int lineOf(String message) {
		Matcher matcher = LINE.matcher(message == null ? "" : message);
		int line = 0;
		while (matcher.find()) {
			line = Integer.parseInt(matcher.group(1));
		}
		return line;
	}

	/** The engine's message without the location prefix it repeats and without a stack trace. */
	private static String clean(String message) {
		String text = message.strip();
		Matcher matcher = LOCATION.matcher(text);
		int located = -1;
		while (matcher.find()) {
			located = matcher.end();
		}
		if (located > 0 && located < text.length()) {
			text = text.substring(located);
		}
		text = LOCATION_SUFFIX.matcher(text).replaceAll("");
		int trace = text.indexOf("\n\tat ");
		if (trace > 0) {
			text = text.substring(0, trace);
		}
		return text.length() > 600 ? text.substring(0, 600) + " ..." : text;
	}

	/** Every message of a cause chain, once. */
	private static String message(Throwable ex) {
		StringBuilder out = new StringBuilder();
		for (Throwable t = ex; t != null; t = t.getCause() == t ? null : t.getCause()) {
			String message = t.getMessage();
			if (message != null && out.indexOf(message) < 0) {
				out.append(out.length() > 0 ? " Cause: " : "").append(message);
			}
		}
		return out.length() == 0 ? ex.getClass().getSimpleName() : out.toString();
	}
}
