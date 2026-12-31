/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.service.openapi.server.stream;

import java.util.Collection;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.annotation.defaults.FormattedDefault;
import com.top_logic.basic.config.order.DisplayOrder;
import com.top_logic.element.changelog.model.Change;
import com.top_logic.element.changelog.model.Update;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.wrap.WrapperHistoryUtils;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.search.expr.config.dom.Expr;
import com.top_logic.model.util.TLModelPartRef;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.error.TopLogicException;

/**
 * {@link EventSource} for the creation, change and deletion of objects.
 */
@Label("Object changes")
public class ChangeEventSource extends EventSource<ChangeEventSource.Config> {

	/**
	 * Configuration options for {@link ChangeEventSource}.
	 */
	@TagName("changes")
	@DisplayOrder({
		Config.NAME,
		Config.DESCRIPTION,
		Config.TYPES,
		Config.KINDS,
		Config.CONTENT,
		Config.SCHEMA,
		Config.EXAMPLE,
	})
	public interface Config extends EventSource.Config<ChangeEventSource> {

		/** @see #getTypes() */
		String TYPES = "types";

		/** @see #getKinds() */
		String KINDS = "kinds";

		/**
		 * The types of the observed objects, including the objects of their specializations.
		 *
		 * <p>
		 * The objects must be stored with history.
		 * </p>
		 */
		@Name(TYPES)
		@Mandatory
		@Format(TLModelPartRef.CommaSeparatedTLModelPartRefs.class)
		List<TLModelPartRef> getTypes();

		/** Setter for {@link #getTypes()}. */
		void setTypes(List<TLModelPartRef> value);

		/**
		 * The kinds of changes that are events.
		 */
		@Name(KINDS)
		@Format(ChangeKind.ListFormat.class)
		@FormattedDefault("created,changed,deleted")
		List<ChangeKind> getKinds();

		/** Setter for {@link #getKinds()}. */
		void setKinds(List<ChangeKind> value);

		/**
		 * {@inheritDoc}
		 *
		 * <p>
		 * The first argument is the object in its version after the change, for a deletion in its last
		 * version. The second argument is the change, an object of the type
		 * <code>tl.changelog:Change</code> that contains only what the account may see.
		 * </p>
		 */
		@Override
		Expr getContent();

	}

	private Set<TLStructuredType> _types;

	private Set<ChangeKind> _kinds;

	/**
	 * Creates a {@link ChangeEventSource} from configuration.
	 *
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public ChangeEventSource(InstantiationContext context, Config config) {
		super(context, config);
	}

	@Override
	void compile(List<String> parameters, boolean withoutSecurity) {
		super.compile(parameters, withoutSecurity);
		_kinds = EnumSet.noneOf(ChangeKind.class);
		_kinds.addAll(getConfig().getKinds());
		_types = new LinkedHashSet<>();
		for (TLModelPartRef ref : getConfig().getTypes()) {
			if (!(ref.resolveType() instanceof TLStructuredType type)) {
				throw new TopLogicException(I18NConstants.ERROR_NO_OBJECT_TYPE__TYPE.fill(ref.qualifiedName()));
			}
			checkHistory(type);
			_types.add(type);
		}
	}

	/**
	 * Changes of objects without history cannot be read later on.
	 */
	static void checkHistory(TLStructuredType type) {
		List<String> tables = WrapperHistoryUtils.tablesWithoutHistory(PersistencyLayer.getKnowledgeBase(), type);
		if (!tables.isEmpty()) {
			throw new TopLogicException(
				I18NConstants.ERROR_NO_HISTORY__TYPE_TABLES.fill(TLModelUtil.qualifiedName(type), tables));
		}
	}

	/**
	 * The observed types.
	 */
	Collection<TLStructuredType> getTypes() {
		return _types;
	}

	/**
	 * Whether the given change is a potential event.
	 */
	boolean accepts(Change change) {
		if (!_kinds.contains(ChangeKind.of(change))) {
			return false;
		}
		if (change instanceof Update update && update.getModifications().isEmpty()) {
			return false;
		}
		TLStructuredType type = change.getObject().tType();
		for (TLStructuredType observed : _types) {
			if (TLModelUtil.isCompatibleType(observed, type)) {
				return true;
			}
		}
		return false;
	}

}
