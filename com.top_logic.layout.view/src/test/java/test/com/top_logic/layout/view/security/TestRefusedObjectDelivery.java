/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.security;

import junit.framework.Test;

import test.com.top_logic.layout.react.servlet.FakeAsyncRequest;
import test.com.top_logic.layout.view.navigation.FixtureViews;

import com.top_logic.base.locking.LockService;
import com.top_logic.basic.xml.TagWriter;
import com.top_logic.knowledge.service.I18NConstants;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.Interaction;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.command.CommandCliqueService;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.mig.html.layout.GlobalModelEventForwarder;
import com.top_logic.model.listen.ModelScope;

/**
 * Tests that an interaction delivers nothing of an object the access check of a unit refuses, also
 * where the content of the unit hears of the object before the check decides.
 *
 * <p>
 * The user may read the refused object, so that its name is not masked: only the check of the unit
 * keeps it from the browser.
 * </p>
 */
public class TestRefusedObjectDelivery extends AbstractModelAccessTest {

	/** The check reads a channel with an initialization function, the content a derived one. */
	private static final String INITIALIZED = "refused-object-initialized.view.xml";

	/** Check and content read derived channels, whose values depend on the name of an object. */
	private static final String COMMITTED = "refused-object-committed.view.xml";

	/** The name of the object by which {@link #COMMITTED} switches to the other one. */
	private static final String SWITCHED = "switched";

	/** The name of {@link #_project}. */
	private static final String ALLOWED_NAME = "project";

	/** The name of {@link #_otherProject}. */
	private static final String REFUSED_NAME = "otherProject";

	private GlobalModelEventForwarder _scope;

	private ReactWindowRegistry _registry;

	private SSEUpdateQueue _queue;

	private DefaultViewChannel _object;

	private ReactControl _root;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			_otherProject.tUpdateByName(VIEWER, _responsible);
			tx.commit();
		}
		_scope = GlobalModelEventForwarder.createForWindow();
		_registry = new ReactWindowRegistry("test");
		_queue = new SSEUpdateQueue();
	}

	@Override
	protected void tearDown() throws Exception {
		if (_root != null) {
			_root.cleanupTree();
		}
		_queue.shutdown();
		super.tearDown();
	}

	/** The content hears of the refused object through a second channel of the same source. */
	public void testSecondChannelOfTheSource() throws Exception {
		display(INITIALIZED);
		try (Interaction interaction = _registry.beginInteraction()) {
			_object.set(_otherProject);
		}
		assertNothingRefused();
	}

	/** A commit makes the channels of the check and of the content yield the refused object. */
	public void testChannelsRecomputedByCommit() throws Exception {
		display(COMMITTED);
		rename(_project, SWITCHED);
		try (Interaction interaction = _registry.beginInteraction()) {
			_scope.synthesizeModelEvents();
		}
		assertNothingRefused();
	}

	private void display(String view) throws Exception {
		ViewContext context = new DefaultViewContext(new DefaultReactContext("", "test", _queue, _registry) {
			@Override
			public ModelScope getModelScope() {
				return _scope;
			}
		});
		_object = new DefaultViewChannel("object");
		_object.set(_project);
		context.registerChannel("object", _object);
		DefaultViewChannel other = new DefaultViewChannel("other");
		other.set(_otherProject);
		context.registerChannel("other", other);

		becomeUser(_responsible);
		_root = (ReactControl) new FixtureViews(TestRefusedObjectDelivery.class).getView(view).createControl(context);
		TagWriter page = new TagWriter();
		_root.write(page);
		assertTrue("The allowed object is displayed.", page.toString().contains(ALLOWED_NAME));
	}

	private void assertNothingRefused() throws Exception {
		FakeAsyncRequest poll = new FakeAsyncRequest();
		_queue.poll(poll.context(), 0, false);
		assertTrue("The refusal is delivered.", poll.done());
		assertFalse(poll.body(), poll.body().contains(REFUSED_NAME));
	}

	/**
	 * The test suite.
	 */
	public static Test suite() {
		return suiteWith(TestRefusedObjectDelivery.class, LockService.Module.INSTANCE,
			FieldControlService.Module.INSTANCE, CommandCliqueService.Module.INSTANCE);
	}

}
