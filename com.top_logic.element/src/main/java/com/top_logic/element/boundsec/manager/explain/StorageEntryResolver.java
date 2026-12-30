/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.boundsec.manager.explain;

import static com.top_logic.knowledge.search.ExpressionFactory.*;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import com.top_logic.basic.CollectionUtil;
import com.top_logic.basic.TLID;
import com.top_logic.element.boundsec.manager.ElementAccessManager;
import com.top_logic.element.boundsec.manager.rule.RoleProvider;
import com.top_logic.knowledge.objects.KnowledgeObject;
import com.top_logic.knowledge.security.SecurityStorage;
import com.top_logic.knowledge.security.SecurityStorage.StorageEntry;
import com.top_logic.knowledge.service.BasicTypes;
import com.top_logic.knowledge.service.KBUtils;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.db2.DBKnowledgeBase;
import com.top_logic.knowledge.wrap.WrapperFactory;
import com.top_logic.model.TLObject;
import com.top_logic.tool.boundsec.wrap.BoundedRole;
import com.top_logic.tool.boundsec.wrap.Group;

/**
 * Resolves entries of the {@link SecurityStorage}, which knows groups, objects and roles by their
 * identifiers only.
 *
 * <p>
 * An entry whose group, object or role no longer exists grants nothing and is not resolved. An entry
 * of existing objects is always resolved, also if its {@link RoleSource source} is not known.
 * </p>
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public class StorageEntryResolver {

	private final ElementAccessManager _accessManager;

	private final Map<TLID, TLObject> _objects;

	/**
	 * Creates a {@link StorageEntryResolver}.
	 *
	 * @param accessManager
	 *        The access manager knowing the role rules.
	 * @param entries
	 *        The entries to resolve. Their objects are loaded at once.
	 */
	public StorageEntryResolver(ElementAccessManager accessManager, Collection<StorageEntry> entries) {
		this(accessManager, loadObjects(entries));
	}

	/**
	 * Creates a {@link StorageEntryResolver} for entries of known objects.
	 *
	 * @param accessManager
	 *        The access manager knowing the role rules.
	 * @param objects
	 *        The objects by their identifiers.
	 */
	StorageEntryResolver(ElementAccessManager accessManager, Map<TLID, TLObject> objects) {
		_accessManager = accessManager;
		_objects = objects;
	}

	/**
	 * Resolves the given entry.
	 *
	 * @param entry
	 *        One of the entries this resolver was created for.
	 * @return <code>null</code> when the group, the object or the role of the entry no longer
	 *         exists.
	 */
	public RoleAssignment resolve(StorageEntry entry) {
		TLObject object = _objects.get(entry.businessObject());
		Group group = Group.getInstance(entry.group());
		BoundedRole role = BoundedRole.getInstance(entry.role());
		if (object == null || group == null || role == null) {
			return null;
		}
		if (entry.isDirectAssignment()) {
			return new RoleAssignment(role, object, group, RoleSource.DIRECT, null);
		}
		RoleProvider rule = _accessManager.getRulefromPersitancyId(Integer.valueOf(entry.reason()));
		return new RoleAssignment(role, object, group, rule == null ? RoleSource.UNKNOWN : RoleSource.RULE, rule);
	}

	/**
	 * The existing objects of the given entries.
	 *
	 * <p>
	 * The storage does not know the type of an object. Therefore, all types are searched: only then,
	 * an object that is not found does not exist.
	 * </p>
	 */
	private static Map<TLID, TLObject> loadObjects(Collection<StorageEntry> entries) {
		Set<TLID> ids = entries.stream().map(StorageEntry::businessObject).collect(Collectors.toSet());
		DBKnowledgeBase kb = (DBKnowledgeBase) PersistencyLayer.getKnowledgeBase();
		Map<TLID, TLObject> result = new HashMap<>();
		for (List<TLID> chunk : CollectionUtil.toIterable(CollectionUtil.chunk(kb.getChunkSize(), ids.iterator()))) {
			List<KnowledgeObject> items = kb.search(queryUnresolved(
				filter(
					anyOf(BasicTypes.OBJECT_TYPE_NAME),
					inLiteralSet(attribute(BasicTypes.ITEM_TYPE_NAME, BasicTypes.IDENTIFIER_ATTRIBUTE_NAME), chunk))));
			for (TLObject object : WrapperFactory.getWrappersForKOsGeneric(items)) {
				result.put(KBUtils.getWrappedObjectName(object), object);
			}
		}
		return result;
	}

}
