/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.element;

import java.util.List;

import junit.framework.Test;

import test.com.top_logic.layout.view.command.ArgumentsProbe;
import test.com.top_logic.layout.view.form.RecordingScope;
import test.com.top_logic.layout.view.security.AbstractModelAccessTest;

import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.time.TimeZones;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.element.model.DynamicModelService;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.knowledge.service.I18NConstants;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.ViewElement;
import com.top_logic.layout.view.ViewLoader;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.model.TLObject;
import com.top_logic.model.listen.ModelScope;
import com.top_logic.model.search.expr.config.SearchBuilder;

/**
 * Base for tests of elements whose configuration excludes some of the displayed objects from the
 * selection by a condition.
 *
 * <p>
 * An element given inline displays the {@link #_first} and the {@link #_second} step of the
 * {@link #_project} on the channel {@link #PROJECT_CHANNEL}, and binds its selection to the channel
 * {@link #SELECTED}. A condition reads the input {@link #LOCKED}, or the name of a step.
 * </p>
 */
public abstract class AbstractSelectableTest extends AbstractModelAccessTest {

	/** Name of the selection channel. */
	protected static final String SELECTED = "selected";

	/** Name of the input the condition reads. */
	protected static final String LOCKED = "locked";

	/** Name of the input holding the project. */
	protected static final String PROJECT_CHANNEL = "project";

	/** An object no element displays. */
	protected static final String FOREIGN = "foreign";

	/** Name of the views given inline. */
	private static final String INLINE_VIEW = "inline-selectable.view.xml";

	private RecordingScope _scope;

	private ViewContext _context;

	/** The channel {@link #SELECTED}. */
	protected DefaultViewChannel _selected;

	/** The channel {@link #LOCKED}. */
	protected DefaultViewChannel _locked;

	/** The first step of the project. */
	protected TLObject _first;

	/** The second step of the project. */
	protected TLObject _second;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		ArgumentsProbe.reset();
		_scope = new RecordingScope();
		_context = new DefaultViewContext(
			new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test")) {
				@Override
				public ModelScope getModelScope() {
					return _scope;
				}
			});
		_selected = register(SELECTED);
		_locked = register(LOCKED);
		register(PROJECT_CHANNEL).set(_project);
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			_first = newStep("first");
			_second = newStep("second");
			_project.tUpdateByName(STEPS, List.of(_first, _second));
			tx.commit();
		}
	}

	@Override
	protected void tearDown() throws Exception {
		ArgumentsProbe.reset();
		_scope = null;
		_context = null;
		_selected = null;
		_locked = null;
		_first = null;
		_second = null;
		super.tearDown();
	}

	private static TLObject newStep(String name) {
		TLObject result = DynamicModelService.getFactoryFor(MODULE).createObject(type(STEP));
		result.tUpdateByName(NAME, name);
		return result;
	}

	/** Registers a channel the view given inline refers to. */
	protected DefaultViewChannel register(String name) {
		DefaultViewChannel channel = new DefaultViewChannel(name);
		register(name, channel);
		return channel;
	}

	/** Registers the given channel under a name the view given inline refers to. */
	protected void register(String name, ViewChannel channel) {
		_context.registerChannel(name, channel);
	}

	/**
	 * Gives the given step another name and reports the change to the displayed elements.
	 */
	protected void renameStep(TLObject step, String name) {
		rename(step, name);
		_scope.reportUpdate(step);
	}

	/**
	 * Gives the project the given steps and reports the change to the displayed elements.
	 */
	protected void setSteps(List<TLObject> steps) {
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			_project.tUpdateByName(STEPS, steps);
			tx.commit();
		}
		_scope.reportUpdate(_project);
	}

	/**
	 * Displays the element of the given view.
	 */
	protected ReactControl attachedControl(String view) throws Exception {
		ReactControl result = createdControl(view);
		result.attach();
		return result;
	}

	/**
	 * Builds the element of the given view without displaying it.
	 */
	protected ReactControl createdControl(String view) throws Exception {
		becomeUser(_root);
		ViewElement.Config config =
			ViewLoader.parseConfig(List.of(CharacterContents.newContent(view, INLINE_VIEW)));
		DefaultInstantiationContext instantiation = new DefaultInstantiationContext(getClass());
		UIElement element = instantiation.getInstance(config.getContent());
		instantiation.checkErrors();
		return (ReactControl) element.createControl(_context);
	}

	/**
	 * Ends the display of the given control.
	 */
	protected static void dispose(ReactControl control) {
		control.detach();
		control.cleanupTree();
	}

	/**
	 * The suite for the given test class, starting the services displaying the objects and the
	 * scripting computing them.
	 */
	protected static Test selectableSuite(Class<? extends AbstractSelectableTest> testClass) {
		return suiteWith(testClass, ThemeFactory.Module.INSTANCE, ResourcesModule.Module.INSTANCE,
			LabelProviderService.Module.INSTANCE, SearchBuilder.Module.INSTANCE, TimeZones.Module.INSTANCE);
	}

}
