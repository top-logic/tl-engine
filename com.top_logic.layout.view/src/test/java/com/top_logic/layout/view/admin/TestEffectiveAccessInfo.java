/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.admin;

import java.util.List;

import junit.framework.Test;

import test.com.top_logic.layout.view.security.AbstractModelAccessTest;

import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.xml.TagUtil;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.provider.MetaLabelProvider;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.ViewElement;
import com.top_logic.layout.view.ViewLoader;
import com.top_logic.layout.view.channel.ChannelConfig;
import com.top_logic.layout.view.channel.ChannelFactory;
import com.top_logic.layout.view.channel.ChannelRef;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.channel.DerivedChannelConfig;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.model.TLClass;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.util.Resources;

/**
 * Tests the text the view of the effective access shows below the account: it tells which role
 * assignments are listed for nothing, a module and a class selected, and none of this with an
 * object.
 */
public class TestEffectiveAccessInfo extends AbstractModelAccessTest {

	private static final String VIEW = "admin/access-control/effective-access.view.xml";

	private static final String SELECTION = "selection";

	private static final String OBJECT = "object";

	private static final String ACCOUNT = "account";

	private static final String INFO = "info";

	private ViewContext _context;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_context = new DefaultViewContext(
			new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test")));
		ViewElement.Config view = (ViewElement.Config) ViewLoader.loadConfig(ViewLoader.fullPath(VIEW));
		DefaultInstantiationContext instantiation = new DefaultInstantiationContext(TestEffectiveAccessInfo.class);
		for (ChannelConfig config : view.getChannels()) {
			if (config instanceof DerivedChannelConfig) {
				ChannelFactory factory = instantiation.getInstance(config);
				instantiation.checkErrors();
				ViewChannel channel = factory.createChannel(_context);
				_context.registerChannel(config.getName(), channel);
				factory.bindChannel(_context, channel);
			} else {
				_context.registerChannel(config.getName(), new DefaultViewChannel(config.getName()));
			}
		}
	}

	@Override
	protected Person initialUser() {
		return _root;
	}

	@Override
	protected void tearDown() throws Exception {
		_context = null;
		super.tearDown();
	}

	/** Without a selection, all roles on any object are listed. */
	public void testNothingSelected() {
		channel(ACCOUNT).set(_responsible);

		assertTells(I18NConstants.EFFECTIVE_ACCESS_NO_OBJECT);
	}

	/** With a module, all roles are listed as well, and a type of it is to be chosen. */
	public void testModuleSelected() {
		channel(ACCOUNT).set(_responsible);
		channel(SELECTION).set(type().getModule());

		assertTells(I18NConstants.EFFECTIVE_ACCESS_NO_TYPE_OF_MODULE__MODULE.fill(label(type().getModule())));
	}

	/** With a class, only the roles on its objects are listed. */
	public void testClassSelected() {
		channel(ACCOUNT).set(_responsible);
		channel(SELECTION).set(type());

		assertTells(I18NConstants.EFFECTIVE_ACCESS_NO_OBJECT_OF_TYPE__TYPE.fill(label(type())));
	}

	/** With an object, no role assignments are listed, until the object is cleared. */
	public void testObjectSelected() {
		channel(ACCOUNT).set(_responsible);
		channel(SELECTION).set(type());
		channel(OBJECT).set(_project);

		assertTells(null);

		channel(OBJECT).set(null);
		assertTells(I18NConstants.EFFECTIVE_ACCESS_NO_OBJECT_OF_TYPE__TYPE.fill(label(type())));
	}

	/** Without an account, only the account is asked for. */
	public void testNoAccount() {
		channel(ACCOUNT).set(_responsible);
		channel(ACCOUNT).set(null);
		channel(SELECTION).set(type());

		assertTrue(info(), info().contains(html(I18NConstants.EFFECTIVE_ACCESS_NO_ACCOUNT)));
		assertTells(null);
	}

	/** Asserts that of the texts about the listed role assignments, exactly the given one is shown. */
	private void assertTells(ResKey expected) {
		String info = info();
		for (ResKey text : List.of(
			I18NConstants.EFFECTIVE_ACCESS_NO_OBJECT,
			I18NConstants.EFFECTIVE_ACCESS_NO_TYPE_OF_MODULE__MODULE.fill(label(type().getModule())),
			I18NConstants.EFFECTIVE_ACCESS_NO_OBJECT_OF_TYPE__TYPE.fill(label(type())))) {
			assertEquals(html(text) + " in: " + info, text.equals(expected), info.contains(html(text)));
		}
	}

	private String info() {
		Object info = channel(INFO).get();
		return info == null ? "" : (String) info;
	}

	private ViewChannel channel(String name) {
		return _context.resolveChannel(new ChannelRef(name));
	}

	private TLClass type() {
		return (TLClass) _project.tType();
	}

	private static String label(Object object) {
		return MetaLabelProvider.INSTANCE.getLabel(object);
	}

	private static String html(ResKey text) {
		return TagUtil.encodeXML(Resources.getInstance().getString(text));
	}

	/** The test suite, starting the scripting the channels are computed with. */
	public static Test suite() {
		return suiteWith(TestEffectiveAccessInfo.class, TypeIndex.Module.INSTANCE, SearchBuilder.Module.INSTANCE);
	}

}
