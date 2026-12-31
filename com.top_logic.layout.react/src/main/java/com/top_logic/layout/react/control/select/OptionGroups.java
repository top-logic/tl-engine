/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.select;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import com.top_logic.layout.LabelComparator;
import com.top_logic.layout.LabelProvider;
import com.top_logic.layout.form.model.utility.MaskedValues;
import com.top_logic.layout.provider.MetaLabelProvider;
import com.top_logic.model.security.DiscoverRight;

/**
 * Divides a list of options into groups shown under a common heading.
 *
 * <p>
 * A function computes for each option the value of its group; options with equal group values
 * form one group, headed by the label of the group value. Options whose group value is
 * {@code null} form the last group, which has no heading. Within a group, the options keep the
 * order of the given list. The groups are sorted by their headings, or follow the order in which
 * the first option of each group appears in the given list.
 * </p>
 *
 * <p>
 * A {@link DiscoverRight#isMasked(Object) masked} option discloses nothing about itself, so it
 * belongs to no group; a group value the current user may not discover is headed by the
 * placeholder of a masked value.
 * </p>
 */
public final class OptionGroups {

	/**
	 * A group of options.
	 *
	 * @param value
	 *        The group value all options of the group share, {@code null} for the group of the
	 *        options belonging to no group.
	 * @param heading
	 *        The heading of the group, {@code null} for the group of the options belonging to no
	 *        group.
	 * @param options
	 *        The options of the group, in the order of the grouped list.
	 */
	public record Group(Object value, String heading, List<Object> options) {
		// Pure data.
	}

	private OptionGroups() {
		// Static utility.
	}

	/**
	 * The labels the headings of the groups are made of: the label of the group value as the
	 * application labels it everywhere, e.g. a translated text for a {@link com.top_logic.basic.util.ResKey}.
	 */
	public static LabelProvider headings() {
		return MaskedValues.labels(MetaLabelProvider.INSTANCE);
	}

	/**
	 * Divides the given options into groups.
	 *
	 * @param options
	 *        The options in the order they are offered in.
	 * @param groupOf
	 *        Computes the group value of an option, {@code null} for an option belonging to no
	 *        group.
	 * @param headings
	 *        The labels of the group values, see {@link #headings()}.
	 * @param byHeading
	 *        Whether the groups are sorted by their headings. Otherwise, they follow the order of
	 *        the first option of each group in the given options.
	 * @return The groups in the order they are shown in, the group of the options belonging to no
	 *         group last. Empty for no options.
	 */
	public static List<Group> group(Collection<?> options, Function<Object, ?> groupOf, LabelProvider headings,
			boolean byHeading) {
		Map<Object, List<Object>> byValue = new LinkedHashMap<>();
		List<Object> ungrouped = new ArrayList<>();
		for (Object option : options) {
			Object value = DiscoverRight.isMasked(option) ? null : groupOf.apply(option);
			if (value == null) {
				ungrouped.add(option);
			} else {
				byValue.computeIfAbsent(value, x -> new ArrayList<>()).add(option);
			}
		}

		List<Group> result = new ArrayList<>(byValue.size() + 1);
		for (Map.Entry<Object, List<Object>> entry : byValue.entrySet()) {
			Object value = entry.getKey();
			result.add(new Group(value, headings.getLabel(value), entry.getValue()));
		}
		if (byHeading && result.size() > 1) {
			Comparator<Object> order = LabelComparator.newCachingInstance(headings);
			result.sort((left, right) -> order.compare(left.value(), right.value()));
		}
		if (!ungrouped.isEmpty()) {
			result.add(new Group(null, null, ungrouped));
		}
		return result;
	}

	/**
	 * The options of the given groups, one group after the other.
	 */
	public static List<Object> options(List<Group> groups) {
		List<Object> result = new ArrayList<>();
		for (Group group : groups) {
			result.addAll(group.options());
		}
		return result;
	}

	/**
	 * Whether the groups of options offered in the given order are sorted by their headings: the
	 * order sorts the options by their labels, or by what they are, as {@link ValueOrder} does.
	 */
	public static boolean sortsByLabel(Comparator<?> optionOrder) {
		return optionOrder instanceof LabelComparator || optionOrder instanceof ValueOrder;
	}

}
