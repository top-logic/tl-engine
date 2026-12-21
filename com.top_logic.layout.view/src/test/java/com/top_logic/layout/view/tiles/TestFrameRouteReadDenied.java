/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.tiles;

import java.util.Collections;
import java.util.List;
import java.util.Map;

import junit.framework.Test;

import test.com.top_logic.layout.view.security.AbstractModelAccessTest;

import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.knowledge.service.I18NConstants;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.react.routing.RouteMatch;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.model.search.expr.ReadDenied;
import com.top_logic.model.search.expr.config.SearchBuilder;

/**
 * Tests that the conversion scripts of a route parameter that read a value the user must not read
 * ({@link ReadDenied}) leave the frame without address and do not restore it, instead of failing
 * the display.
 *
 * <p>
 * The denied read is a real one: the attribute {@value #CLASSIFIED} of a project may be read by no
 * role, so the {@link #_responsible} user of the {@link #_project} is denied, while the super-user
 * reads it.
 * </p>
 */
public class TestFrameRouteReadDenied extends AbstractModelAccessTest {

	private static final String PARAM = "item";

	private static final String CLASSIFIED_VALUE = "classified-of-project";

	private static final String READ_CLASSIFIED = "$p.get(`" + qualified(PROJECT) + "#" + CLASSIFIED + "`)";

	private Map<String, List<ViewChannel>> _inputs;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			_project.tUpdateByName(CLASSIFIED, CLASSIFIED_VALUE);
			tx.commit();
		}
		DefaultViewChannel input = new DefaultViewChannel("p");
		input.set(_project);
		_inputs = Map.of(PARAM, List.of(input));
	}

	@Override
	protected Person initialUser() {
		return _root;
	}

	@Override
	protected void tearDown() throws Exception {
		_inputs = null;
		super.tearDown();
	}

	/**
	 * A frame whose address is computed by reading a denied value cannot be addressed, and a URL
	 * whose conversion reads a denied value restores no frame.
	 */
	public void testDeniedParamHasNoAddress() throws Exception {
		FrameRoute route = FrameRoute.create(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY,
			frame("<frame id='item' route='item/:item' view='item.view.xml'>"
				+ "<param name='" + PARAM + "' inputs='p' expr=\"" + READ_CLASSIFIED + "\""
				+ " reverse=\"if(" + READ_CLASSIFIED + " != null, $value, null)\"/>"
				+ "</frame>"));
		RouteMatch match = route.pattern().match("item/42");
		assertNotNull(match);

		assertEquals("The super-user addresses the frame.", "item/" + CLASSIFIED_VALUE,
			route.segment(Map.of(PARAM, "42"), _inputs));
		assertEquals("The super-user restores the frame.", Map.of(PARAM, "42"),
			route.resolveParams(match, List.of(), _inputs));

		becomeUser(_responsible);
		assertNull("A denied read leaves the frame without address.",
			route.segment(Map.of(PARAM, "42"), _inputs));
		assertNull("A denied read restores no frame.", route.resolveParams(match, List.of(), _inputs));
	}

	private static FrameRouteConfig frame(String xml) throws ConfigurationException {
		DefaultInstantiationContext context = new DefaultInstantiationContext(TestFrameRouteReadDenied.class);
		ConfigurationReader reader = new ConfigurationReader(context,
			Collections.singletonMap("frame", TypedConfiguration.getConfigurationDescriptor(FrameRouteConfig.class)));
		reader.setSource(CharacterContents.newContent(xml));
		FrameRouteConfig result = (FrameRouteConfig) reader.read();
		context.checkErrors();
		return result;
	}

	/**
	 * The test suite, starting the scripting the conversions are computed with.
	 */
	public static Test suite() {
		return suiteWith(TestFrameRouteReadDenied.class, TypeIndex.Module.INSTANCE, SearchBuilder.Module.INSTANCE);
	}

}
