/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.element.boundsec.manager;

import java.io.IOException;
import java.util.Collection;
import java.util.Collections;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

import com.top_logic.basic.CollectionUtil;
import com.top_logic.basic.config.AbstractConfiguredInstance;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.element.boundsec.manager.rule.BaseObjects;
import com.top_logic.element.boundsec.manager.rule.PathElement;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.tool.boundsec.wrap.Group;

/**
 * {@link PathElement} leading from every object to the group with a configured name, counting how
 * often it is navigated.
 */
public class CountingGroupPath extends AbstractConfiguredInstance<CountingGroupPath.Config> implements PathElement {

	/**
	 * Configuration of a {@link CountingGroupPath}.
	 */
	public interface Config extends PolymorphicConfiguration<CountingGroupPath> {

		/** Property name of {@link #getGroup()}. */
		String GROUP = "group";

		/** Property name of {@link #getCounter()}. */
		String COUNTER = "counter";

		/**
		 * Name of the group the path leads to.
		 */
		@Name(GROUP)
		@Mandatory
		String getGroup();

		/**
		 * Name of the counter that counts the navigations.
		 */
		@Name(COUNTER)
		@Mandatory
		String getCounter();

	}

	private static final Map<String, AtomicInteger> COUNTERS = new ConcurrentHashMap<>();

	/**
	 * Creates a {@link CountingGroupPath} from configuration.
	 */
	public CountingGroupPath(InstantiationContext context, Config config) {
		super(context, config);
	}

	/**
	 * How often a path with the given counter was navigated since the last {@link #resetCounters()}.
	 */
	public static int count(String counter) {
		AtomicInteger result = COUNTERS.get(counter);
		return result == null ? 0 : result.get();
	}

	/**
	 * Resets all counters.
	 */
	public static void resetCounters() {
		COUNTERS.clear();
	}

	@Override
	public Collection<TLStructuredTypePart> getRelevantParts() {
		return Collections.emptySet();
	}

	@Override
	public Collection<? extends TLObject> getValues(TLObject base) {
		COUNTERS.computeIfAbsent(getConfig().getCounter(), key -> new AtomicInteger()).incrementAndGet();
		return CollectionUtil.singletonOrEmptySet(Group.getGroupByName(getConfig().getGroup()));
	}

	@Override
	public BaseObjects<? extends Collection<? extends TLObject>> getSources(TLObject destination) {
		return BaseObjects.all();
	}

	@Override
	public BaseObjects<? extends Collection<? extends TLObject>> getPathBase(TLObject element,
			TLStructuredTypePart part, Supplier<?> partValue) {
		return BaseObjects.of(Collections.emptySet());
	}

	@Override
	public void appendForTooltip(Appendable out) throws IOException {
		out.append("Group: ").append(getConfig().getGroup());
	}

}
