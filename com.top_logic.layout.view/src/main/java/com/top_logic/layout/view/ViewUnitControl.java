/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view;

import java.util.Collection;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import com.top_logic.basic.Logger;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.exception.I18NFailure;
import com.top_logic.layout.react.control.CommandErrors;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.layout.CollapseForwarder;
import com.top_logic.layout.react.control.layout.CollapsibleChild;
import com.top_logic.layout.react.control.layout.ReactStackControl;
import com.top_logic.util.error.ErrorReporting;

/**
 * The boundary of a unit of the view: a {@link ReactStackControl} that builds its single child
 * from a {@link Content} and shows a placeholder in its place when building fails.
 *
 * <p>
 * Units are the parts of a view that fail on their own: a referenced view file, the content of a
 * navigation item, of a tab, of a window or dialog. A {@link RuntimeException} thrown while the
 * content is built is logged and replaces only this unit with a placeholder (see
 * {@link ViewLoadError#createBuildErrorControl}), so the enclosing application keeps rendering. A
 * problem the user can be told about - an {@link I18NFailure} that is no
 * {@link ErrorReporting#isInternalError(Throwable) internal error}, e.g. a script reading a
 * value the user must not read - is logged at info level only, and the placeholder shows its
 * message ({@link ViewLoadError#createBuildProblemControl}). The placeholder offers to build the
 * unit again ({@link #rebuild()}). {@link Error}s are not caught.
 * </p>
 *
 * <p>
 * A content built on demand - when a tab is first shown, or anew after a channel changed - is built
 * through {@link #create(ViewContext, Content)}: a content that builds without failure is used as it
 * is, so the boundary adds nothing to the display of a working view; only a failing one is replaced
 * by a {@link ViewUnitControl} showing the placeholder.
 * </p>
 *
 * <p>
 * A unit showing a view file (see {@link #forView(ViewContext, String, ViewElement)}) also
 * implements {@link ViewReloadListener}: it is notified by {@link ViewContext#fireViewChanged(Set)}
 * after the View Designer saves modified files, and rebuilds itself from the re-parsed file when
 * its view path is among the changed paths. So does a unit whose content offers a command of the
 * changed view (see {@link #registerDependency(ViewContext, ViewContext)}). A view file that can no
 * longer be loaded is shown as the {@link ViewLoadError#createControl load error placeholder}.
 * </p>
 *
 * <p>
 * The unit is transparent for its container: in a pane of a split panel, it hands the container
 * to its content (see {@link CollapsibleChild}), so that a panel included with a
 * {@code <view-ref>} shrinks or frees its pane just like a panel standing in the pane itself. In the
 * same way, the content learns whether it is {@link #setShownAlone(boolean) shown alone}.
 * </p>
 *
 * <p>
 * The unit is a column holding the content. In a form grid, the column takes one cell of the grid,
 * unless it {@link #setFullLine(boolean) spans the whole row}.
 * </p>
 *
 * @see ReferenceElement
 * @see ViewServlet
 */
public class ViewUnitControl extends ReactStackControl implements ViewReloadListener, CollapsibleChild {

	/**
	 * Builds the content of a {@link ViewUnitControl}.
	 */
	@FunctionalInterface
	public interface Content {

		/**
		 * Creates the control tree of the unit.
		 *
		 * @param context
		 *        The context of the unit.
		 * @return The control to display in the unit.
		 * @throws ConfigurationException
		 *         If the view the content is built from cannot be loaded.
		 */
		ReactControl build(ViewContext context) throws ConfigurationException;
	}

	private final String _viewPath;

	private final ViewContext _viewContext;

	private final Content _content;

	/**
	 * The paths of the other view files the content takes something from, see
	 * {@link #registerDependency(ViewContext, ViewContext)}.
	 */
	private final Set<String> _dependencies = new HashSet<>();

	/** Makes the content take part in the layout around this unit. */
	private final CollapseForwarder _collapse = new CollapseForwarder();

	/**
	 * Creates a {@link ViewUnitControl} that is not backed by a view file.
	 *
	 * @param viewContext
	 *        The {@link ViewContext} the content is built in.
	 * @param content
	 *        Builds the content, initially and on every {@link #rebuild()}.
	 */
	public ViewUnitControl(ViewContext viewContext, Content content) {
		this(viewContext, null, content);
	}

	/**
	 * Creates a {@link ViewUnitControl}.
	 *
	 * @param viewContext
	 *        The {@link ViewContext} the content is built in.
	 * @param viewPath
	 *        The full path to the view file the content shows (e.g.
	 *        {@code /WEB-INF/views/app.view.xml}): the unit is rebuilt when the file changes.
	 *        {@code null} for a content not backed by a view file.
	 * @param content
	 *        Builds the content, initially and on every {@link #rebuild()}.
	 */
	public ViewUnitControl(ViewContext viewContext, String viewPath, Content content) {
		this(viewContext, viewPath, content, null);
	}

	/**
	 * Creates a {@link ViewUnitControl} whose first build may already have failed.
	 *
	 * @param failure
	 *        The failure of the first build, {@code null} to build the content now.
	 */
	private ViewUnitControl(ViewContext viewContext, String viewPath, Content content, Exception failure) {
		super(viewContext, List.of());
		_viewPath = viewPath;
		_viewContext = viewPath == null ? viewContext
			: ViewBuildObserver.enter(viewContext.withScope(ViewUnitControl.class, this), viewPath);
		_content = content;
		if (viewPath != null) {
			viewContext.addViewReloadListener(this);
			addCleanupAction(() -> _viewContext.removeViewReloadListener(this));
		}
		setChildren(List.of(failure == null ? build() : placeholder(failure)));
	}

	/**
	 * Builds a content on demand, within a unit boundary.
	 *
	 * @param viewContext
	 *        The {@link ViewContext} the content is built in.
	 * @param content
	 *        Builds the content.
	 * @return The built content itself, or a {@link ViewUnitControl} showing the placeholder if
	 *         building failed. The placeholder builds the content again on request.
	 */
	public static ReactControl create(ViewContext viewContext, Content content) {
		return create(viewContext, null, content);
	}

	/**
	 * Builds a content on demand, within a unit boundary.
	 *
	 * @param viewContext
	 *        The {@link ViewContext} the content is built in.
	 * @param viewPath
	 *        The full path to the view file the content shows, {@code null} for a content not
	 *        backed by a view file. A placeholder shown for the content is rebuilt when the file
	 *        changes.
	 * @param content
	 *        Builds the content.
	 * @return The built content itself, or a {@link ViewUnitControl} showing the placeholder if
	 *         building failed. The placeholder builds the content again on request.
	 */
	public static ReactControl create(ViewContext viewContext, String viewPath, Content content) {
		try {
			return content.build(viewContext);
		} catch (ConfigurationException | RuntimeException ex) {
			return new ViewUnitControl(viewContext, viewPath, content, ex);
		}
	}

	/**
	 * Creates a {@link ViewUnitControl} showing a view file.
	 *
	 * @param viewContext
	 *        The {@link ViewContext} the view is built in.
	 * @param viewPath
	 *        The full path to the view file (e.g. {@code /WEB-INF/views/app.view.xml}).
	 * @param view
	 *        The view loaded from the file, built initially. A {@link #rebuild()} parses the file
	 *        anew.
	 * @return The unit displaying the view.
	 */
	public static ViewUnitControl forView(ViewContext viewContext, String viewPath, ViewElement view) {
		return forView(viewContext, viewPath, view, Set.of());
	}

	/**
	 * Creates a {@link ViewUnitControl} showing a view file whose channels of the given names are
	 * bound by the embedding.
	 *
	 * <p>
	 * Every build - the first one and the one after the file changed - checks that the view
	 * declares the bound channels, see {@link ViewBindings#checkDeclared(ViewElement, String, Collection)}.
	 * A view that does not is shown as the placeholder of a view that cannot be loaded.
	 * </p>
	 *
	 * @param viewContext
	 *        The {@link ViewContext} the view is built in, holding the bound channels.
	 * @param viewPath
	 *        The full path to the view file (e.g. {@code /WEB-INF/views/app.view.xml}).
	 * @param view
	 *        The view loaded from the file, built initially. A {@link #rebuild()} parses the file
	 *        anew.
	 * @param boundChannels
	 *        The names of the channels of the view the embedding binds.
	 * @return The unit displaying the view.
	 */
	public static ViewUnitControl forView(ViewContext viewContext, String viewPath, ViewElement view,
			Collection<String> boundChannels) {
		return new ViewUnitControl(viewContext, viewPath, new ViewFileContent(viewPath, view, boundChannels));
	}

	/**
	 * Remembers that a content built in the first context keeps something of the content built in the
	 * second one, so that the unit of the first is built anew when the view file of the second changes.
	 *
	 * @param dependent
	 *        The context of the content to build anew.
	 * @param source
	 *        The context of the content that is built from the view file to follow.
	 */
	public static void registerDependency(ViewContext dependent, ViewContext source) {
		ViewUnitControl unit = dependent.getScope(ViewUnitControl.class);
		ViewUnitControl sourceUnit = source.getScope(ViewUnitControl.class);
		if (unit != null && sourceUnit != null && unit != sourceUnit) {
			unit._dependencies.add(sourceUnit._viewPath);
		}
	}

	/**
	 * The full path of the view file the content built in the given context belongs to, {@code null}
	 * if no unit showing a view file encloses it.
	 */
	static String enclosingView(ViewContext context) {
		ViewUnitControl unit = context.getScope(ViewUnitControl.class);
		return unit == null ? null : unit._viewPath;
	}

	@Override
	public void viewChanged(Set<String> changedPaths) {
		if (isDisposed()) {
			// Replaced when the unit around this one was built anew for the same change.
			return;
		}
		if (!changedPaths.contains(_viewPath) && Collections.disjoint(changedPaths, _dependencies)) {
			return;
		}
		Logger.debug(() -> "Reloading view " + _viewPath + ".", ViewUnitControl.class);
		rebuild();
	}

	/**
	 * Disposes the displayed control tree and builds the content anew.
	 *
	 * <p>
	 * Used both when the view file of the unit changed and when the user asks to try again after
	 * building failed.
	 * </p>
	 */
	public void rebuild() {
		cleanupChildren();
		ReactControl content = build();
		setChildren(List.of(content));
		// Built from the same view: a content that was collapsed is so again.
		_collapse.handOver(content);
	}

	/**
	 * Hands the given container on to the content of this unit.
	 */
	@Override
	public void setCollapseContainer(CollapseContainer container) {
		_collapse.setCollapseContainer(container, content());
	}

	/**
	 * Hands the information on to the content of this unit, also to one {@link #rebuild() built}
	 * later.
	 */
	@Override
	public void setShownAlone(boolean shownAlone) {
		_collapse.setShownAlone(shownAlone, content());
	}

	private ReactControl content() {
		List<ReactControl> children = getChildren();
		return children.isEmpty() ? null : children.get(0);
	}

	/**
	 * Builds the content, or the placeholder reporting why that failed.
	 */
	private ReactControl build() {
		_dependencies.clear();
		try {
			return _content.build(_viewContext);
		} catch (ConfigurationException | RuntimeException ex) {
			return placeholder(ex);
		}
	}

	/**
	 * Logs the given failure of building the content and creates the placeholder reporting it.
	 *
	 * @param failure
	 *        A {@link ConfigurationException} for a view that could not be loaded, a
	 *        {@link RuntimeException} for a content that could not be built.
	 */
	private ReactControl placeholder(Exception failure) {
		if (failure instanceof ConfigurationException) {
			// Reported to an observer by the placeholder.
			Logger.error("Rendering a placeholder for the view that could not be loaded: " + _viewPath, failure,
				ViewUnitControl.class);
			return ViewLoadError.createControl(_viewContext, _viewPath, failure);
		}
		ViewBuildObserver.reportFailure(_viewContext, _viewPath, failure);
		if (!ErrorReporting.isInternalError(failure)) {
			// A problem the user is told about, e.g. a script reading a value the user must not
			// read: no malfunction worth an error log entry.
			Logger.info("Rendering the message of a problem for the view unit that could not be built"
				+ (_viewPath == null ? "" : " (" + _viewPath + ")") + ": " + CommandErrors.logText(failure),
				ViewUnitControl.class);
			return ViewLoadError.createBuildProblemControl(_viewContext, CommandErrors.reason(failure),
				context -> rebuild());
		}
		Logger.error("Rendering a placeholder for the view unit that could not be built"
			+ (_viewPath == null ? "." : ": " + _viewPath), failure, ViewUnitControl.class);
		return ViewLoadError.createBuildErrorControl(_viewContext, _viewPath, new Date(), failure,
			context -> rebuild());
	}

	/**
	 * Structural: this control is an invisible unit boundary and is elided from the headless
	 * projection.
	 */
	@Override
	public boolean scriptingTransparent() {
		return true;
	}

	/**
	 * {@link Content} of a view file: builds the view loaded in advance first, and parses the file
	 * anew for every later build.
	 */
	private static final class ViewFileContent implements Content {

		private final String _path;

		private final Collection<String> _boundChannels;

		private ViewElement _initial;

		ViewFileContent(String path, ViewElement initial, Collection<String> boundChannels) {
			_path = path;
			_initial = initial;
			_boundChannels = boundChannels;
		}

		@Override
		public ReactControl build(ViewContext context) throws ConfigurationException {
			ViewElement view = _initial;
			if (view == null) {
				view = ViewLoader.loadView(_path);
			} else {
				_initial = null;
			}
			ViewBindings.checkDeclared(view, _path, _boundChannels);
			return (ReactControl) context.createControl(view);
		}
	}
}
