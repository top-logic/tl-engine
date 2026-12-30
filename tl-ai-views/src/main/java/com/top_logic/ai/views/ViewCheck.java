/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.views;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import com.top_logic.ai.views.source.ViewSource;
import com.top_logic.basic.BufferingProtocol;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.constraint.check.ConstraintChecker;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewElement;
import com.top_logic.layout.view.element.AppShellElement;
import com.top_logic.layout.view.element.FullPageElement;
import com.top_logic.layout.view.element.WindowElement;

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
 *
 * <p>
 * A view that does not work by itself is checked where the application shows it: in the views
 * embedding it, directly or through further ones, and in the form an annotation of the model shows it
 * in. What it gets there - a form for its fields, the value of a channel - is not missing.
 * </p>
 *
 * <p>
 * Content a view withholds for want of an object - by an access check, a <code>&lt;switch&gt;</code> or a
 * <code>&lt;visible-if&gt;</code> - may rely on that object, so what fails there is no problem. Only a
 * change that breaks another view shown there is one, see {@link #checkChange(Map, Map)}.
 * </p>
 *
 * <p>
 * The same holds for a view the application shows only for an object - the entry of a list, the card of
 * a tile, a dialog opened with a value - while no view builds it, because the list is empty, say. What is
 * wrong whatever the object is stays a problem: the text itself, an unknown command or channel, a form
 * missing in a dialog.
 * </p>
 */
public final class ViewCheck {

	private static final Pattern LINE = Pattern.compile("line (\\d+)", Pattern.CASE_INSENSITIVE);

	private static final Pattern LOCATION = Pattern.compile("\\S+ line \\d+ column \\d+: ");

	private static final Pattern LOCATION_SUFFIX = Pattern.compile(" at \\S+ line \\d+ column \\d+\\.?");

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
		CheckedViews views = parse(candidates, findings);
		return check(views, findings);
	}

	/**
	 * The given texts as views; what is wrong with a text itself is added to the given findings.
	 */
	private static CheckedViews parse(Map<String, String> candidates, List<Finding> findings) {
		CheckedViews views = new CheckedViews(candidates);
		for (Map.Entry<String, String> entry : candidates.entrySet()) {
			if (entry.getValue() != null) {
				parse(entry.getKey(), entry.getValue(), views, findings);
			}
		}
		return views;
	}

	private static List<Finding> check(CheckedViews views, List<Finding> parsed) {
		// A view shown by several of the checked ones fails in each of them.
		Set<Finding> findings = new LinkedHashSet<>(parsed);
		for (CheckedViews.Page page : views.checked()) {
			findings.addAll(checkPage(page, views));
		}
		return new ArrayList<>(findings);
	}

	/**
	 * Checks a page on its own and, if something is wrong with it, where the application shows it: a
	 * view gets from the ones around it what it does not have by itself, a form for its fields or a
	 * value of a channel.
	 */
	private static Set<Finding> checkPage(CheckedViews.Page page, CheckedViews views) {
		Set<Finding> text = new HashSet<>();
		Set<Finding> findings = whereShown(page, false, views, text);
		if (text.containsAll(findings)
			|| !isShownForObjectOnly(page, views, new HashSet<>(Set.of(page.resource())))) {
			return findings;
		}

		Set<Finding> result = new LinkedHashSet<>(findings);
		result.retainAll(text);
		if (page.complete()) {
			result.addAll(missingForm(page, findings, views));
		}
		return result;
	}

	/**
	 * Whether the application shows the view only for an object, which the check does not have: views
	 * refer to it, but none of them builds it - a list without entries, a dialog - or only one that is
	 * itself shown for an object only.
	 *
	 * @param visited
	 *        The views looked at already.
	 */
	private static boolean isShownForObjectOnly(CheckedViews.Page page, CheckedViews views, Set<String> visited) {
		if (page.complete() && page.element().getChannelNames().isEmpty()) {
			// A dialog that is given nothing.
			return false;
		}
		boolean result = false;
		for (CheckedViews.Page embedding : views.embedding(page.resource())) {
			if (embedding.resource().equals(page.resource())) {
				// The form of an annotation shows the view for its object.
				result = true;
				continue;
			}
			if (!refersTo(views, embedding, page) || !visited.add(embedding.resource())) {
				continue;
			}
			PageBuild around = new PageBuild(embedding, views, page.resource());
			around.run();
			if (around.showsWatched() && !isShownForObjectOnly(embedding, views, visited)) {
				return false;
			}
			result = true;
		}
		return result;
	}

	private static boolean refersTo(CheckedViews views, CheckedViews.Page page, CheckedViews.Page referenced) {
		try {
			return views.refersTo(page.resource(), referenced.resource());
		} catch (ConfigurationException ex) {
			// Such a view shows nothing.
			return false;
		}
	}

	/**
	 * Those of the given findings that a form around the page would resolve. Nothing surrounds a
	 * dialog, so the form is missing whatever object the dialog is opened for.
	 */
	private static Set<Finding> missingForm(CheckedViews.Page page, Set<Finding> findings, CheckedViews views) {
		PageBuild inForm = new PageBuild(CheckedViews.inForm(page.resource(), ""), views, page.resource());
		inForm.run();
		Set<Finding> result = new LinkedHashSet<>(findings);
		inForm.findingsOfWatched(findings, false).forEach(result::removeAll);
		return result;
	}

	/**
	 * What is wrong with the given page where the application shows it, whether it is shown for an
	 * object or not.
	 *
	 * @param withheld
	 *        Whether to return what is wrong with the content the page withholds, instead of what it
	 *        displays.
	 * @param text
	 *        Receives the findings whose cause is the text of a view, see
	 *        {@link PageBuild#textFindings()}.
	 */
	private static Set<Finding> whereShown(CheckedViews.Page page, boolean withheld, CheckedViews views,
			Set<Finding> text) {
		PageBuild alone = new PageBuild(page, views, null);
		alone.run();
		text.addAll(alone.textFindings());
		return whereShown(page, withheld ? alone.withheldFindings() : alone.findings(), withheld, views, text);
	}

	/**
	 * What remains of the given findings of a page on its own where the application shows it.
	 *
	 * @param withheld
	 *        Whether the findings are those of the content the page withholds.
	 */
	private static Set<Finding> whereShown(CheckedViews.Page page, Set<Finding> findings, boolean withheld,
			CheckedViews views, Set<Finding> text) {
		if (findings.isEmpty() || page.complete()) {
			return findings;
		}

		// The nearest place that explains something may not explain all: the view next to it binds a
		// channel, one further out has the form.
		Set<Finding> result = findings;
		Set<String> visited = new HashSet<>(Set.of(page.resource()));
		List<String> shown = List.of(page.resource());
		while (!shown.isEmpty() && !result.isEmpty()) {
			List<String> outer = new ArrayList<>();
			for (String view : shown) {
				for (CheckedViews.Page embedding : views.embedding(view)) {
					// The page standing for an annotation is named by the view it shows.
					boolean generated = embedding.resource().equals(view);
					if (!generated && !visited.add(embedding.resource())) {
						continue;
					}
					PageBuild around = new PageBuild(embedding, views, page.resource());
					around.run();
					text.addAll(around.textFindings());
					for (Set<Finding> place : around.findingsOfWatched(findings, withheld)) {
						if (!place.containsAll(findings) && (result == findings || place.size() < result.size())) {
							result = place;
						}
					}
					if (!generated && !embedding.complete()) {
						outer.add(embedding.resource());
					}
				}
			}
			shown = outer;
		}
		return result;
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
		List<Finding> parsed = new ArrayList<>();
		CheckedViews views = parse(after, parsed);
		CheckedViews viewsBefore = parse(before, new ArrayList<>());

		Set<Finding> findings = new LinkedHashSet<>(check(views, parsed));
		if (!changed.containsAll(findings.stream().map(Finding::view).toList())) {
			Set<Finding> known = new HashSet<>(check(before));
			findings.removeIf(finding -> !changed.contains(finding.view()) && known.contains(finding));
		}
		Set<Finding> withheld = checkForObject(views);
		withheld.removeIf(finding -> changed.contains(finding.view()));
		if (!withheld.isEmpty()) {
			withheld.removeAll(checkForObject(viewsBefore));
			withheld.removeIf(finding -> isKnown(finding, viewsBefore));
			findings.addAll(withheld);
		}
		return new ArrayList<>(findings);
	}

	/**
	 * What is wrong with the checked views and the ones they show, also where they are shown only for
	 * an object. That is no defect by itself: a view may rely on the object it is shown for.
	 */
	private static Set<Finding> checkForObject(CheckedViews views) {
		Set<Finding> findings = new LinkedHashSet<>();
		for (CheckedViews.Page page : views.checked()) {
			findings.addAll(whereShown(page, true, views, new HashSet<>()));
			findings.addAll(whereShown(page, false, views, new HashSet<>()));
		}
		return findings;
	}

	/** Whether the finding is one of its view in the given views, wherever they show it. */
	private static boolean isKnown(Finding finding, CheckedViews views) {
		try {
			return whereShown(views.page(ViewFiles.resource(finding.view())), false, views, new HashSet<>())
				.contains(finding);
		} catch (ConfigurationException ex) {
			// The view cannot even be loaded.
			return true;
		}
	}

	/**
	 * Checks one view as it would be with the given text.
	 */
	public static List<Finding> check(String resource, String text) {
		return check(Collections.singletonMap(resource, text));
	}

	/**
	 * Reads and instantiates the given view text and makes it known to the given views, unless
	 * something is wrong with it.
	 */
	private static void parse(String resource, String text, CheckedViews views, List<Finding> findings) {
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

		views.use(new CheckedViews.Page(resource, (ViewElement) element, isComplete(config)));
	}

	/**
	 * Whether nothing surrounds the given view where it is displayed: the shell of an application, a
	 * page filling the window, or a dialog. Any other view may be embedded in another one.
	 */
	static boolean isComplete(ViewElement.Config view) {
		return view.getContent() instanceof AppShellElement.Config
			|| view.getContent() instanceof FullPageElement.Config
			|| view.getContent() instanceof WindowElement.Config;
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

	static int lineOf(String message) {
		Matcher matcher = LINE.matcher(message == null ? "" : message);
		int line = 0;
		while (matcher.find()) {
			line = Integer.parseInt(matcher.group(1));
		}
		return line;
	}

	/** The engine's message without the location prefix it repeats and without a stack trace. */
	static String clean(String message) {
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
	static String message(Throwable ex) {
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
