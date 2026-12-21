/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.channel;

import java.util.Collections;

import junit.framework.Test;

import test.com.top_logic.layout.view.security.AbstractModelAccessTest;

import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.knowledge.service.I18NConstants;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.model.search.expr.ReadDenied;
import com.top_logic.model.search.expr.config.SearchBuilder;

/**
 * Tests that a channel whose script reads a value the user must not read ({@link ReadDenied})
 * holds no value instead of failing, see {@link InputScript#valueOrNone(InputFunction, InputValues)}.
 *
 * <p>
 * The denied read is a real one: the attribute {@value #CLASSIFIED} of a project may be read by no
 * role, so the {@link #_responsible} user of the {@link #_project} is denied, while the super-user
 * reads it.
 * </p>
 */
public class TestChannelReadDenied extends AbstractModelAccessTest {

	private static final String INPUT = "selected";

	/** The value of {@value #CLASSIFIED} of the {@link #_project}. */
	private static final String CLASSIFIED_VALUE = "classified-of-project";

	/** A script reading the {@value #CLASSIFIED} attribute of the input. */
	private static final String READ_CLASSIFIED = "$p.get(`" + qualified(PROJECT) + "#" + CLASSIFIED + "`)";

	private ViewContext _context;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_context = new DefaultViewContext(
			new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test")));
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			_project.tUpdateByName(CLASSIFIED, CLASSIFIED_VALUE);
			tx.commit();
		}
		DefaultViewChannel input = new DefaultViewChannel(INPUT);
		_context.registerChannel(INPUT, input);
		input.set(_project);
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

	/**
	 * The initialization function of a value channel that reads a value the user must not read
	 * leaves the channel empty.
	 */
	public void testInitDeniedIsEmpty() throws Exception {
		String xml = "<channel name='c' inputs='" + INPUT + " as p' init=\"" + READ_CLASSIFIED + "\"/>";

		assertEquals("The super-user reads the value.", CLASSIFIED_VALUE,
			channel(ValueChannelConfig.class, xml).get());

		becomeUser(_responsible);
		assertNull(channel(ValueChannelConfig.class, xml).get());
	}

	/**
	 * The expression of a derived channel that reads a value the user must not read leaves the
	 * channel empty.
	 */
	public void testDerivedDeniedIsEmpty() throws Exception {
		String xml = "<derived-channel name='c' inputs='" + INPUT + " as p' expr=\"" + READ_CLASSIFIED + "\"/>";

		assertEquals("The super-user reads the value.", CLASSIFIED_VALUE,
			channel(DerivedChannelConfig.class, xml).get());

		becomeUser(_responsible);
		assertNull(channel(DerivedChannelConfig.class, xml).get());
	}

	private ViewChannel channel(Class<? extends ChannelConfig> type, String xml) throws ConfigurationException {
		ChannelConfig config = (ChannelConfig) read(type, xml);
		DefaultInstantiationContext context = new DefaultInstantiationContext(TestChannelReadDenied.class);
		ChannelFactory factory = context.getInstance(config);
		context.checkErrors();
		ViewChannel channel = factory.createChannel(_context);
		factory.bindChannel(_context, channel);
		return channel;
	}

	private static ConfigurationItem read(Class<? extends ConfigurationItem> type, String xml)
			throws ConfigurationException {
		DefaultInstantiationContext context = new DefaultInstantiationContext(TestChannelReadDenied.class);
		String tag = xml.substring(1, xml.indexOf(' '));
		ConfigurationReader reader = new ConfigurationReader(context,
			Collections.singletonMap(tag, TypedConfiguration.getConfigurationDescriptor(type)));
		reader.setSource(CharacterContents.newContent(xml));
		ConfigurationItem result = reader.read();
		context.checkErrors();
		return result;
	}

	/**
	 * The test suite, starting the scripting the channels are computed with.
	 */
	public static Test suite() {
		return suiteWith(TestChannelReadDenied.class, TypeIndex.Module.INSTANCE, SearchBuilder.Module.INSTANCE);
	}

}
