/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.knowledge.wrap.person;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.ComponentTestUtils;
import test.com.top_logic.basic.AssertProtocol;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.element.layout.scripting.recorder.ref.TestTransientTLObjectNaming;
import test.com.top_logic.element.meta.TestWithModelExtension;

import com.top_logic.base.services.simpleajax.RequestLockFactory;
import com.top_logic.basic.config.misc.TypedConfigUtil;
import com.top_logic.knowledge.wrap.person.Homepage.ChannelValue;
import com.top_logic.knowledge.wrap.person.Homepage.Path;
import com.top_logic.layout.LayoutLinker;
import com.top_logic.layout.basic.DefaultDisplayContext;
import com.top_logic.layout.scripting.recorder.ScriptingRecorder;
import com.top_logic.layout.scripting.recorder.ref.ModelResolver;
import com.top_logic.layout.scripting.runtime.LiveActionContext;
import com.top_logic.mig.html.layout.LayoutStorage;
import com.top_logic.mig.html.layout.MainLayout;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.impl.TransientModelFactory;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.tool.boundsec.CommandHandlerFactory;
import com.top_logic.tool.boundsec.wrap.SecurityComponentCache;

/**
 * Test for {@link HomepageImpl}.
 */
public class TestHomepageImpl extends TestWithModelExtension {

	/**
	 * A transient object in multiple channels is a single object in the stored homepage.
	 */
	public void testTransientObjectInMultipleChannels() throws Exception {
		File layout = ComponentTestUtils.getLayoutFile(TestHomepageImpl.class, "main.layout.xml");
		MainLayout mainLayout =
			ComponentTestUtils.createMainLayout(ComponentTestUtils.getTestLayoutScope(layout));
		mainLayout.acceptVisitorRecursively(new LayoutLinker(new AssertProtocol()));
		mainLayout.setVisible(true);

		TLClass type = (TLClass) TLModelUtil.resolveQualifiedName(TestTransientTLObjectNaming.class.getName() + ":B");
		TLObject model = TransientModelFactory.createTransientObject(type);
		model.tUpdateByName("name", "b1");
		mainLayout.getComponentByName(ComponentTestUtils.newComponentName(layout, "first")).setModel(model);

		HomepageImpl homepage = TypedConfigUtil.newConfiguredInstance(HomepageImpl.class);
		homepage.fillConfigFrom(mainLayout, false);

		LiveActionContext context = new LiveActionContext(null, mainLayout, DefaultDisplayContext.getDisplayContext());
		List<Object> values = new ArrayList<>();
		for (Path path : homepage.getConfig().getComponentPaths()) {
			for (ChannelValue channelValue : path.getChannelValues().values()) {
				values.add(homepage.locateModel(context, channelValue.getValue()));
			}
		}
		assertEquals("Models of the first two components are stored.", 2, values.size());
		assertEquals("b1", ((TLObject) values.get(0)).tValueByName("name"));
		assertSame(values.get(0), values.get(1));
	}

	/**
	 * A cumulative {@link Test} for all tests in {@link TestHomepageImpl}.
	 */
	public static Test suite() {
		Test test = new TestSuite(TestHomepageImpl.class);
		test = new ModelExtensionTestSetup(test, TestTransientTLObjectNaming.class);
		test = ServiceTestSetup.createSetup(test,
			ModelResolver.Module.INSTANCE,
			ScriptingRecorder.Module.INSTANCE,
			CommandHandlerFactory.Module.INSTANCE,
			SecurityComponentCache.Module.INSTANCE,
			RequestLockFactory.Module.INSTANCE,
			LayoutStorage.Module.INSTANCE);
		return suite(test);
	}

}
