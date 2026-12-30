/*
 * SPDX-FileCopyrightText: 2008 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.knowledge.security;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Function;

import com.top_logic.base.cluster.ClusterManager;
import com.top_logic.base.cluster.ClusterManager.PropertyType;
import com.top_logic.base.cluster.PendingChangeException;
import com.top_logic.basic.ArrayUtil;
import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.CollectionUtil;
import com.top_logic.basic.DebugHelper;
import com.top_logic.basic.IdentifierUtil;
import com.top_logic.basic.InteractionContext;
import com.top_logic.basic.Logger;
import com.top_logic.basic.Reloadable;
import com.top_logic.basic.TLID;
import com.top_logic.basic.col.TypedAnnotatable;
import com.top_logic.basic.col.TypedAnnotatable.Property;
import com.top_logic.basic.config.ConfiguredInstance;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.db.model.DBIndex;
import com.top_logic.basic.db.model.DBSchemaFactory;
import com.top_logic.basic.db.model.DBTable;
import com.top_logic.basic.db.model.util.SchemaExtraction;
import com.top_logic.basic.sql.CommitContext;
import com.top_logic.basic.sql.ConnectionPool;
import com.top_logic.basic.sql.ConnectionPoolRegistry;
import com.top_logic.basic.sql.DB2Helper;
import com.top_logic.basic.sql.DBHelper;
import com.top_logic.basic.sql.DBType;
import com.top_logic.basic.sql.MySQLHelper;
import com.top_logic.basic.sql.OracleHelper;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.basic.sql.PostgreSQLHelper;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.basic.util.StopWatch;
import com.top_logic.dob.MetaObject;
import com.top_logic.dob.identifier.ObjectKey;
import com.top_logic.knowledge.objects.KnowledgeItem;
import com.top_logic.knowledge.objects.KnowledgeObject;
import com.top_logic.knowledge.service.CommitHandler;
import com.top_logic.knowledge.service.KBUtils;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.SimpleCommitHandler;
import com.top_logic.knowledge.service.StorageException;
import com.top_logic.knowledge.service.ThreadLocalCommitable;
import com.top_logic.knowledge.wrap.Wrapper;
import com.top_logic.model.TLObject;
import com.top_logic.tool.boundsec.BoundObject;
import com.top_logic.tool.boundsec.BoundRole;
import com.top_logic.tool.boundsec.manager.AccessManager;
import com.top_logic.tool.boundsec.wrap.BoundedRole;
import com.top_logic.tool.boundsec.wrap.Group;
import com.top_logic.util.db.DBUtil;
import com.top_logic.util.db.DBUtil.ResultAsBoolean;
import com.top_logic.util.db.DBUtil.ResultAsIdList;
import com.top_logic.util.db.DBUtil.ResultAsIntList;
import com.top_logic.util.db.DBUtil.ResultAsMapFromStringToWrapperList;
import com.top_logic.util.db.ResultExtractor;

/**
 * Storage for permissions.
 * 
 * <p>
 * The storage contains tuples of the form (group, business object, role, reason) meaning "a group
 * has a role on a business object for a reason".
 * </p>
 * 
 * @see #startUp(AccessManager) For initialization with an {@link AccessManager} before usage.
 * 
 * @author <a href="mailto:CBR@top-logic.com">CBR</a>
 */
public class SecurityStorage implements ConfiguredInstance<SecurityStorage.Config>, Reloadable {

	/**
	 * {@link TypedConfiguration} interface for the {@link SecurityStorage}.
	 */
	public interface Config extends PolymorphicConfiguration<SecurityStorage> {

		/** Property name of {@link #getDisableIndex()}. */
		String DISABLE_INDEX = "disable-index";

		/**
		 * @see SecurityStorage#disableIndex
		 */
		@Name(DISABLE_INDEX)
		boolean getDisableIndex();

	}

	/** Marker for the thread that starts the reload of this storage. */
	public static final Property<Boolean> RELOADING_THREAD =
		TypedAnnotatable.property(Boolean.class, "rebuild thread", Boolean.FALSE);

	/** Name of the {@link MetaObject} describing the {@link SecurityStorage}. */
	public static final String SECURITY_STORAGE_OBJECT_NAME = "SecurityStorage";

    /** The database table name for the security data. */
    public static final String TABLE_NAME = "SECURITY_STORAGE";

    /* The attributes of the security storage. */

    /** Column of the group (or person) that has the role. */
    public static final String ATTRIBUTE_GROUP = "TARGET";
    /** Column of the business object on which the role is granted. */
    public static final String ATTRIBUTE_BUSINESS_OBJECT = "BUSINESS_OBJECT";
    /** Column of the granted role. */
    public static final String ATTRIBUTE_ROLE = "ROLE";
    /** Column of the reason why the role is granted. */
    public static final String ATTRIBUTE_REASON = "REASON";

    /* Properties for cluster manager */

    /** Cluster property storing whether the security storage is updated automatically. */
    public static final String PROPERTY_AUTOUPDATE = "sec_store_autoupdate";
    /** Cluster property storing whether the security storage is currently being rebuilt. */
    public static final String PROPERTY_REBUILDING = "sec_store_rebuilding";

    /** The default index of the security storage. */
    public static final String DEFAULT_INDEX_NAME = "BORR_INDEX";

    /** The attributes of the security storage. */
    public static final String[] ATTRIBUTES = new String[] { ATTRIBUTE_GROUP, ATTRIBUTE_BUSINESS_OBJECT, ATTRIBUTE_ROLE, ATTRIBUTE_REASON };

    /** Special ID for {@code hasRole} association reason. */
	public static final Short REASON_HAS_ROLE = Short.valueOf((short) -1);

	/** Special ID for reason indicating a dirty storage. */
	public static final Short REASON_DIRTY = Short.valueOf((short) -2);

    /** Special ID for unknown reason. */
	public static final Short REASON_UNKNOWN = Short.valueOf(Short.MIN_VALUE);

	private static final Long DIRTY = Long.valueOf(-2);

    /** Special entry to indicate that security storage may be dirty and should be reloaded at next application startup. */
	public static final Object[] DIRTY_FLAG = new Object[] { DIRTY, DIRTY, DIRTY, REASON_DIRTY };

    /** Maximum objects to remove simultaneous within one SQL statement to avoid too large SQL statements. */
    public static final int MAX_LIST_LENGTH = 256;

    /** Saves the executor to execute SQL statements. */
    protected SecurityStorageExecutor executor;

    /**
     * Flag indicating whether to disable database index while reloading or not.
     */
    protected boolean disableIndex = false;

    /**
	 * Switch to enable or disable automatic storage update on relevant changes. This switch should
	 * be left on in normal case, but before great changes (e.g. a data import) this function should
	 * be disabled until the end of the changes. Don't forget to update the storage manually after
	 * the changes by calling the {@link #resetStorage()} method. This flag is turned on by default
	 * in the {@link #startUp(AccessManager)} method.
	 */
	boolean autoUpdate = false;

    /** Flag indicating whether the security storage is currently rebuilding its entries. */
	Boolean rebuildFlag = Boolean.FALSE;

    /**
     * @see #getAccessManager()
     */
	private AccessManager accessManager;

	private final Config _config;

	private final SecurityStorageClusterManagerListener _clusterManagerListener;

	/**
	 * Called by the {@link TypedConfiguration} for creating a {@link SecurityStorage}.
	 * <p>
	 * <b>Don't call directly.</b> Use
	 * {@link InstantiationContext#getInstance(PolymorphicConfiguration)} instead.
	 * </p>
	 * <p>
	 * <b>Call {@link #startUp(AccessManager)} to pass the {@link AccessManager} before using the
	 * {@link SecurityStorage}.</b>
	 * </p>
	 * 
	 * @param context
	 *        For error reporting and instantiation of dependent configured objects.
	 * @param config
	 *        The configuration for the new instance.
	 */
	@CalledByReflection
	public SecurityStorage(InstantiationContext context, Config config) {
		_config = config;
		executor = createExecutor(context);
		disableIndex = config.getDisableIndex();
		_clusterManagerListener = new SecurityStorageClusterManagerListener(this);
        initClusterManagerProperty();
    }

	private SecurityStorageExecutor createExecutor(InstantiationContext context) {
		try {
			return createExecutor(ConnectionPoolRegistry.getDefaultConnectionPool());
		} catch (SQLException ex) {
			String message = "Failed to initialize storage.";
			context.error(message, new StorageException(message, ex));
			return null;
		}
	}

	private void initClusterManagerProperty() {
		ClusterManager cm = ClusterManager.getInstance();
        if (!cm.isDeclared(PROPERTY_AUTOUPDATE)) {
        	cm.declareValue(PROPERTY_AUTOUPDATE, PropertyType.BOOLEAN);
        }
        if (!cm.isDeclared(PROPERTY_REBUILDING)) {
        	cm.declareValue(PROPERTY_REBUILDING, PropertyType.BOOLEAN);
        }
	}

	@Override
	public Config getConfig() {
		return _config;
	}

    /**
     * Returns the {@link AccessManager} which uses this {@link SecurityStorage}.
     */
	protected AccessManager getAccessManager() {
    	return accessManager;
    }

    /**
     * Creates the {@link SecurityStorageExecutor} to use to execute SQL statements. Hook for
     * subclasses to create own {@link SecurityStorageExecutor}s.
     *
     * @param connectionPool
     *        The connection pool to borrow DB connections from
     * @return the {@link SecurityStorageExecutor} to use
     * @throws SQLException
     *         if creation of the executor fails
     */
    protected SecurityStorageExecutor createExecutor(ConnectionPool connectionPool) throws SQLException {
		DBHelper sqlDialect = connectionPool.getSQLDialect();
		if (sqlDialect instanceof MySQLHelper) {
			return new SecurityStorageMySQLExecutor(connectionPool);
		}
		if (sqlDialect instanceof OracleHelper) {
			return new SecurityStorageOracleExecutor(connectionPool);
		}
		if (sqlDialect instanceof DB2Helper) {
			return new SecurityStorageDB2Executor(connectionPool);
		}
		if (sqlDialect instanceof PostgreSQLHelper) {
			return new SecurityStoragePostgreSQLExecutor(connectionPool);
		}
		// Add here more DBSpecific executors and maybe version checks
		return new SecurityStorageExecutor(connectionPool);
    }

    // Query interface:
    // ----------------

    // Requests

    /**
     * Checks, whether the given group has the given role on the given business object as
     * reason of the given reason. The parameters are given within a string array in order
     * as specified in the {@link #ATTRIBUTES} field. All parameters may be
     * <code>null</code> to indicate that a result from at least on of all objects of this
     * type is desired.
     *
     * @param aVector
     *            the parameter array, must be of length 4 or <code>null</code>
     * @return <code>true</code>, if an entry with the given parameters exists in the
     *         storage, <code>false</code> otherwise
     * @throws StorageException
     *             if some error occurs while requesting the database
     */
	public boolean hasRole(Object[] aVector) throws StorageException {
        try {
            return executor.hasRole(aVector);
        }
        catch (SQLException e) {
            throw new StorageException("Error while requesting the database.", e);
        }
    }



    /**
     * Checks whether one of the given groups has one of the given roles on one of the given
     * business objects. All parameters must be lists of IDs and must not be
     * <code>null</code>.
     *
     * @param aGroupIDList
     *            the list of group IDs to check for roles
     * @param aBusinessObjectIDList
     *            the list of business object IDs to check for roles
     * @param aRoleIDList
     *            the list of role IDs to check for
     * @return <code>true</code>, if one of the given groups has one of the given roles
     *         on one of the given business objects, <code>false</code> otherwise
     * @throws StorageException
     *             if some error occurs while requesting the database
     */
	public boolean hasRole(Collection<TLID> aGroupIDList, Collection<TLID> aBusinessObjectIDList,
			Collection<TLID> aRoleIDList) throws StorageException {
        if (CollectionUtil.isEmptyOrNull(aGroupIDList) || CollectionUtil.isEmptyOrNull(aBusinessObjectIDList) || CollectionUtil.isEmptyOrNull(aRoleIDList)) {
            return false;
        }
        try {
            return executor.hasRoleFromCollection(aGroupIDList, aBusinessObjectIDList, aRoleIDList);
        }
        catch (SQLException e) {
            throw new StorageException("Error while requesting the database.", e);
        }
    }



	/**
	 * Checks whether one of the given groups has one of the given roles on any business object.
	 *
	 * @param groupIDs
	 *        The IDs of the groups to check for roles.
	 * @param roleIDs
	 *        The IDs of the roles to check for.
	 * @return Whether the storage contains an entry for one of the given groups and one of the
	 *         given roles. <code>false</code>, when one of the given collections is empty or
	 *         <code>null</code>.
	 * @throws StorageException
	 *         If some error occurs while requesting the database.
	 */
	public boolean hasRoleOnAnyObject(Collection<TLID> groupIDs, Collection<TLID> roleIDs)
			throws StorageException {
		if (CollectionUtil.isEmptyOrNull(groupIDs) || CollectionUtil.isEmptyOrNull(roleIDs)) {
			return false;
		}
		try {
			return executor.hasRoleOnAnyObjectFromCollection(groupIDs, roleIDs);
		} catch (SQLException e) {
			throw new StorageException("Error while requesting the database.", e);
		}
	}

    /**
     * Gets all roles the given group has on the given business object for the given reason.
     * All parameters may be <code>null</code> to indicate that a result from all objects
     * of this type is desired. The parameters are given within a string array in order
     * as specified in the {@link #ATTRIBUTES} field. All parameters may be
     * <code>null</code> to indicate that a result from at least on of all objects of this
     * type is desired.
     *
     * <p>
     * An entry whose role was deleted is left out: a deleted role grants nothing.
     * </p>
     *
     * @param aVector
     *            the parameter array, must be of length 4 or <code>null</code>
     * @return a (possible empty) list of {@link BoundedRole}s, the given group has on the given
     *         business object for the given reason
     * @throws StorageException
     *             if some error occurs while requesting the database
     */
	public List<BoundedRole> getRoles(Object[] aVector) throws StorageException {
        try {
            return executor.getRoles(aVector);
        }
        catch (SQLException e) {
            throw new StorageException("Error while requesting the database.", e);
        }
    }

    /**
     * Gets all roles the given groups have on the given business objects. All parameters
     * must be lists of IDs and must not be <code>null</code>.
     *
     * <p>
     * An entry whose role was deleted is left out: a deleted role grants nothing.
     * </p>
     *
     * @param aGroupIDList
     *            the list of group IDs to get the roles for
     * @param aBusinessObjectIDList
     *            the list of business object IDs to get the roles for
     * @return a (possible empty) list of {@link BoundedRole}s, the given groups have on the given
     *         business objects
     * @throws StorageException
     *             if some error occurs while requesting the database
     */
	public List<BoundedRole> getRoles(Collection<TLID> aGroupIDList, Collection<TLID> aBusinessObjectIDList)
			throws StorageException {
        if (CollectionUtil.isEmptyOrNull(aGroupIDList) || CollectionUtil.isEmptyOrNull(aBusinessObjectIDList)) {
            return Collections.emptyList();
        }
        try {
            return executor.getRolesFromCollection(aGroupIDList, aBusinessObjectIDList);
        }
        catch (SQLException e) {
            throw new StorageException("Error while requesting the database.", e);
        }
    }



    /**
     * Gets all business objects, on which the given group has the given role. The
     * parameters are given within a string array in order as specified in the
     * {@link #ATTRIBUTES} field. All parameters may be <code>null</code> to indicate that a
     * result from at least on of all objects of this type is desired.
     *
     * @param aVector
     *        the parameter array, must be of length 4 or <code>null</code>
     * @return a (possible empty) list of strings (business object IDs), on which the given
     *         group has the given role.
     * @throws StorageException
     *         if some error occurs while requesting the database
     */
	public List<TLID> getBusinessObjects(Object[] aVector) throws StorageException {
        try {
            return executor.getBusinessObjectIds(aVector);
        }
        catch (SQLException e) {
            throw new StorageException("Error while requesting the database.", e);
        }
    }

    /**
     * Gets all business objects on which one of the given groups have one of the given
     * roles. All parameters must be lists of IDs and must not be <code>null</code>.
     *
     * @param aGroupIDList
     *        the list of group IDs to get the business objects for
     * @param aRoleIDList
     *        the list of role IDs to get the business objects for
     * @return a (possible empty) list of business objects, on which one of the given groups
     *         have one of the given roles
     * @throws StorageException
     *         if some error occurs while requesting the database
     */
	public List<TLID> getBusinessObjectIds(Collection<TLID> aGroupIDList, Collection<TLID> aRoleIDList)
			throws StorageException {
        if (CollectionUtil.isEmptyOrNull(aGroupIDList) || CollectionUtil.isEmptyOrNull(aRoleIDList)) {
			return Collections.emptyList();
        }
        try {
			return executor.getBusinessObjectIdsFromCollection(aGroupIDList, aRoleIDList);
        }
        catch (SQLException e) {
            throw new StorageException("Error while requesting the database.", e);
        }
    }

	/**
	 * Gets all business objects from the given list on which one of the given groups has one of the
	 * given roles. All parameters must be lists of IDs and must not be <code>null</code>.
	 *
	 * @param aGroupIDList
	 *        the list of group IDs to get the business objects for
	 * @param aRoleIDList
	 *        the list of role IDs to get the business objects for
	 * @param aBusinessObjectIDList
	 *        the list of business object IDs to check
	 * @return a (possible empty) sublist of the given business objects list, on which one of the
	 *         given groups have one of the given roles
	 * @throws StorageException
	 *         if some error occurs while requesting the database
	 */
	public List<TLID> getBusinessObjectIds(Collection<TLID> aGroupIDList, Collection<TLID> aRoleIDList,
			List<TLID> aBusinessObjectIDList) throws StorageException {
		if (CollectionUtil.isEmptyOrNull(aGroupIDList) || CollectionUtil.isEmptyOrNull(aRoleIDList)
			|| CollectionUtil.isEmptyOrNull(aBusinessObjectIDList)) {
			return Collections.emptyList();
		}
		try {
			return executor.getBusinessObjectsIdsFromCollection(aGroupIDList, aRoleIDList, aBusinessObjectIDList);
		} catch (SQLException e) {
			throw new StorageException("Error while requesting the database.", e);
		}
	}


    /**
     * Gets all reasons, the given group has the given role on the given business object
     * for. The parameters are given within a string array in order as specified in the
     * {@link #ATTRIBUTES} field. All parameters may be <code>null</code> to indicate that
     * a result from at least on of all objects of this type is desired.
     *
     * @param aVector
     *            the parameter array, must be of length 4 or <code>null</code>
     * @return a (possible empty) list of strings (reason IDs), the given group has the
     *         given role on the given business object for
     * @throws StorageException
     *             if some error occurs while requesting the database
     */
	public List<Integer> getReasons(Object[] aVector) throws StorageException {
        try {
            return executor.getReasons(aVector);
        }
        catch (SQLException e) {
            throw new StorageException("Error while requesting the database.", e);
        }
    }



	/**
	 * The entries of the storage restricted to the given groups, business objects and roles.
	 *
	 * <p>
	 * Each restriction is optional: <code>null</code> does not restrict the column, an empty
	 * collection matches no entry.
	 * </p>
	 *
	 * @param groupIDs
	 *        The identifiers of the {@link Group}s whose entries are requested, <code>null</code>
	 *        for the entries of all groups.
	 * @param businessObjectIDs
	 *        The identifiers of the business objects whose entries are requested,
	 *        <code>null</code> for the entries on all objects.
	 * @param roleIDs
	 *        The identifiers of the {@link BoundedRole}s whose entries are requested,
	 *        <code>null</code> for the entries of all roles.
	 * @return The matching entries, without duplicates.
	 * @throws StorageException
	 *         If some error occurs while requesting the database.
	 */
	public List<StorageEntry> getEntries(Collection<TLID> groupIDs, Collection<TLID> businessObjectIDs,
			Collection<TLID> roleIDs) throws StorageException {
		if (isEmptyRestriction(groupIDs) || isEmptyRestriction(businessObjectIDs) || isEmptyRestriction(roleIDs)) {
			return Collections.emptyList();
		}
		try {
			return executor.getEntries(groupIDs, businessObjectIDs, roleIDs);
		} catch (SQLException e) {
			throw new StorageException("Error while requesting the database.", e);
		}
	}

	/**
	 * The entries stored for the given reason on the given business objects.
	 *
	 * @param reason
	 *        The reason of the requested entries, see {@link StorageEntry#reason()}.
	 * @param businessObjectIDs
	 *        The identifiers of the business objects whose entries are requested.
	 * @return The matching entries, without duplicates.
	 * @throws StorageException
	 *         If some error occurs while requesting the database.
	 */
	public List<StorageEntry> getEntriesOfReason(int reason, Collection<TLID> businessObjectIDs)
			throws StorageException {
		if (businessObjectIDs.isEmpty()) {
			return Collections.emptyList();
		}
		try {
			return executor.getEntriesOfReason(reason, businessObjectIDs);
		} catch (SQLException e) {
			throw new StorageException("Error while requesting the database.", e);
		}
	}

	private static boolean isEmptyRestriction(Collection<TLID> ids) {
		return ids != null && ids.isEmpty();
	}

	/**
	 * An entry of the storage: the {@link #group()} has the {@link #role()} on the
	 * {@link #businessObject()} for the {@link #reason()}.
	 *
	 * @param group
	 *        The identifier of the {@link Group} holding the role.
	 * @param businessObject
	 *        The identifier of the business object the role is held on.
	 * @param role
	 *        The identifier of the {@link BoundedRole} held.
	 * @param reason
	 *        Why the role is held: {@link SecurityStorage#REASON_HAS_ROLE} for a direct role
	 *        assignment, otherwise the persistency identifier of the role rule delivering the
	 *        role.
	 */
	public record StorageEntry(TLID group, TLID businessObject, TLID role, int reason) {

		/**
		 * Whether the role is held by a direct role assignment.
		 */
		public boolean isDirectAssignment() {
			return reason == REASON_HAS_ROLE.intValue();
		}

	}

    /**
     * Gets all groups which have the given role on the given business object. The
     * parameters are given within a string array in order as specified in the
     * {@link #ATTRIBUTES} field. All parameters may be <code>null</code> to indicate that
     * a result from at least on of all objects of this type is desired.
     *
     * <p>
     * An entry whose group was deleted is left out: a deleted group holds no role.
     * </p>
     *
     * @param aVector
     *        the parameter array, must be of length 4 or <code>null</code>
     * @return a (possible empty) list of groups which have the given role on
     *         the given business object
     * @throws StorageException
     *         if some error occurs while requesting the database
     */
	public List<Group> getGroups(Object[] aVector) throws StorageException {
        try {
            return executor.getGroups(aVector);
        }
        catch (SQLException e) {
            throw new StorageException("Error while requesting the database.", e);
        }
    }

    /**
     * Gets all groups which have the given role on the given business object. All
     * parameters may be <code>null</code> to indicate that a result from all objects of
     * this type is desired.
     *
     * <p>
     * An entry whose group was deleted is left out: a deleted group holds no role.
     * </p>
     *
     * @return a (possible empty) list of groups which have the given role on
     *         the given business object
     * @throws StorageException
     *         if some error occurs while requesting the database
     */
    public List<Group> getGroups(BoundObject aBusinessObject, BoundRole aRole) throws StorageException {
		return getGroups(new Object[] { null, aBusinessObject == null ? null : securityId(aBusinessObject),
			aRole == null ? null : securityId(aRole), null });
    }



    // Insert

    /**
     * Inserts multiple entries to the database.
     *
     * @param vectors
     *        a list of vectors as required by the {@link #insert(Object[])} method.
     * @return the amount of entries that have been inserted (= vectors.size() except the
     *         entries which were already in the database)
     * @throws StorageException
     *         if some error occurs while requesting the database
     */
    protected int multiInsert(List<Object[]> vectors) throws StorageException {
        if (vectors == null) {
            throw new IllegalArgumentException("Illegal Arguments: vectors must not be null.");
        }
        if (vectors.isEmpty()) return 0;
        try {
            // Sort vectors and remove duplicates for better insert performance.
            // This requires that the primary key of the database table is
            // TARGET, BUSINESS_OBJECT, ROLE, REASON.
            Collections.sort(vectors, new Comparator<Object[]>() {
                @Override
				public int compare(Object[] vector1, Object[] vector2) {
                    return ArrayUtil.compare(vector1, vector2);
                }
            });
            removeDuplicates(vectors);
            return executor.multiInsertIgnore(vectors);
        }
        catch (SQLException e) {
            throw new StorageException("Error while requesting the database.", e);
        }
    }

    /**
     * Removes duplicate entries from the given vector list (sets duplicate values to
     * <code>null</code>). This method requires that the given list is sorted.
     */
    private void removeDuplicates(List<Object[]> vectors) {
    	Object[] last = null;
        for (int i = 0, length = vectors.size(); i < length; i++) {
        	Object[] vector = vectors.get(i);
            if (ArrayUtil.equals(last, vector)) vectors.set(i, null);
            last = vector;
        }
    }

    /**
     * Deletes and inserts multiple entries to the database.
     *
     * @param deleteVectors
     *        a list of vectors as required by the {@link #remove(Object[])} method.
     * @param insertVectors
     *        a list of vectors as required by the {@link #insert(Object[])} method.
     * @return the amount of entries that have been changed (= {@code deleteVectors.size()} +
     *         {@code insertVectors.size()})
     * @throws StorageException
     *         if some error occurs while requesting the database
     */
    protected int multiDeleteAndInsert(List<Object[]> deleteVectors, List<Object[]> insertVectors) throws StorageException {
        if (deleteVectors == null || insertVectors == null) {
            throw new IllegalArgumentException("Illegal Arguments: vectors must not be null.");
        }
        if (deleteVectors.isEmpty() && insertVectors.isEmpty()) return 0;
        try {
            // Sort vectors and remove duplicates for better insert performance.
            // This requires that the primary key of the database table is
            // TARGET, BUSINESS_OBJECT, ROLE, REASON.
            Collections.sort(deleteVectors, new Comparator<Object[]>() {
                @Override
				public int compare(Object[] vector1, Object[] vector2) {
                    return ArrayUtil.compare(vector1, vector2);
                }
            });
            Collections.sort(insertVectors, new Comparator<Object[]>() {
                @Override
				public int compare(Object[] vector1, Object[] vector2) {
                    return ArrayUtil.compare(vector1, vector2);
                }
            });
            int theChangeCount = 0;
            theChangeCount += executor.multiDelete(deleteVectors);
            theChangeCount += executor.multiInsert(insertVectors);
            return theChangeCount;
        }
        catch (SQLException e) {
            throw new StorageException("Error while requesting the database.", e);
        }
    }



    /**
     * Inserts an entry to the database: The given group has the given role an the given
     * business object for the given reason. Each parameter must NOT be <code>null</code>.
     * The parameters are given within a string array in order as specified in the
     * {@link #ATTRIBUTES} field.
     *
     * @param aVector
     *            the parameter array, must be of length 4.
     * @return <code>true</code> if a entry has been inserted, <code>false</code> if the
     *         entry was already in the database
     * @throws StorageException
     *             if some error occurs while requesting the database
     */
    public boolean insert(Object[] aVector) throws StorageException {
        if (aVector == null || aVector.length != 4 || aVector[0] == null || aVector[1] == null || aVector[2] == null || aVector[3] == null) {
            throw new IllegalArgumentException("Illegal Arguments: aVector must be of length 4 and no parameter must be null.");
        }
        try {
            return executor.insertIgnore(aVector);
        }
        catch (SQLException e) {
            throw new StorageException("Error while requesting the database.", e);
        }
    }

    /**
     * Inserts an entry to the database: The given group has the given role an the given
     * business object for the given reason. Each parameter must NOT be <code>null</code>.
     *
     * @return <code>true</code> if a entry has been inserted, <code>false</code> if the
     *         entry was already in the database
     * @throws StorageException
     *             if some error occurs while requesting the database
     */
	public boolean insert(TLID aGroupID, TLID aBusinessObjectID, TLID aRoleID, TLID aRuleID) throws StorageException {
        return insert(new Object[] {aGroupID, aBusinessObjectID, aRoleID, aRuleID});
    }

    /**
     * Inserts an entry to the database: The given group has the given role an the given
     * business object for the given reason. Each parameter must NOT be <code>null</code>.
     *
     * @return <code>true</code> if a entry has been inserted, <code>false</code> if the
     *         entry was already in the database
     * @throws StorageException
     *             if some error occurs while requesting the database
     */
    public boolean insert(Group aGroup, Wrapper aBusinessObject, BoundRole aRole, String aRuleID) throws StorageException {
        if (aGroup == null || aBusinessObject == null || aRole == null || aRuleID == null) {
            throw new IllegalArgumentException("Illegal Arguments: No parameter must be null.");
        }
		return insert(new Object[] { securityId(aGroup), objectId(aBusinessObject),
			securityId(aRole), aRuleID });
    }

    /**
	 * Inserts an entry from a {@link BoundedRole#ROLE_ASSIGNMENT_OBJECT_NAME} to the database: The
	 * given group has the given role an the given business object for the {@link #REASON_HAS_ROLE
	 * "hasRole"} reason. The parameter must NOT be <code>null</code>.
	 *
	 * @param roleAssignment
	 *        The {@link BoundedRole#ROLE_ASSIGNMENT_OBJECT_NAME assignment} to insert.
	 * @return <code>true</code> if a entry has been inserted, <code>false</code> if the entry was
	 *         already in the database
	 * @throws StorageException
	 *         if some error occurs while requesting the database
	 */
	public boolean insert(KnowledgeItem/* <hasRole> */ roleAssignment) throws StorageException {
		ensureRoleAssignment(roleAssignment);
        try {
			return insert(new Object[] {
				objectId(roleAssignment.getReferencedKey(BoundedRole.ATTRIBUTE_OWNER)),
				objectId(roleAssignment.getReferencedKey(BoundedRole.ATTRIBUTE_OBJECT)),
				objectId(roleAssignment.getReferencedKey(BoundedRole.ATTRIBUTE_ROLE)),
				REASON_HAS_ROLE });
        }
        catch (Exception e) {
            throw new StorageException("Can't get necessary informations from the KA.", e);
        }
    }

	private void ensureRoleAssignment(KnowledgeItem roleAssignment) {
		if (roleAssignment == null
				|| !roleAssignment.tTable().getName().equals(BoundedRole.ROLE_ASSIGNMENT_OBJECT_NAME)) {
			throw new IllegalArgumentException(
				"Illegal argument: The item must have type " + BoundedRole.ROLE_ASSIGNMENT_OBJECT_NAME);
        }
	}

    // Remove

    /**
     * Removes the entry with the given parameters from the database. Each parameter may be
     * <code>null</code> to indicate that all entries regardless of this parameter shall
     * be removed. The parameters are given within a string array in order as specified in
     * the {@link #ATTRIBUTES} field.
     *
     * @param aVector
     *            the parameter array
     * @return the amount of entries that have been deleted from the database
     * @throws StorageException
     *             if some error occurs while requesting the database
     */
	public int remove(Object[] aVector) throws StorageException {
        try {
            return executor.remove(aVector);
        }
        catch (SQLException e) {
            throw new StorageException("Error while requesting the database.", e);
        }
    }

    /**
     * Removes the entry with the given parameters from the database. The vector must be of
     * length 4, the first parameter must be <code>null</code>, all others must NOT be
     * <code>null</code>. The parameters are given within a string array in order as
     * specified in the {@link #ATTRIBUTES} field. This methods speeds up deleting entries
     * for all users.
     *
     * @param aVector
     *            the parameter array
     * @return the amount of entries that have been deleted from the database
     * @throws StorageException
     *             if some error occurs while requesting the database
     */
	public int removeForAllTargets(Object[] aVector) throws StorageException {
        if (aVector == null || aVector[0] != null || aVector[1] == null || aVector[2] == null || aVector[3] == null) {
            Logger.error("Illegal Arguments: aVector must be of length 4, the first parameter must be null, all others must NOT be null.", SecurityStorage.class);
            return 0;
            //throw new IllegalArgumentException("Illegal Arguments: aVector must be of length 4, the first parameter must be null, all others must NOT be null.");
        }
        try {
            return executor.removeForAllTargets(aVector);
        }
        catch (SQLException e) {
            throw new StorageException("Error while requesting the database.", e);
        }
    }

    /**
     * Removes the entry with the given parameters from the database. Each parameter may be
     * <code>null</code> to indicate that all entries regardless of this parameter shall
     * be removed.
     *
     * @return the amount of entries that have been deleted from the database
     * @throws StorageException
     *             if some error occurs while requesting the database
     */
	public int remove(TLID aGroupID, TLID aBusinessObjectID, TLID aRoleID, TLID aRuleID) throws StorageException {
        return remove(new Object[] {aGroupID, aBusinessObjectID, aRoleID, aRuleID});
    }

    /**
     * Removes the entry with the given parameters from the database. Each parameter may be
     * <code>null</code> to indicate that all entries regardless of this parameter shall
     * be removed.
     *
     * @return the amount of entries that have been deleted from the database
     * @throws StorageException
     *             if some error occurs while requesting the database
     */
    public int remove(Group aGroup, Wrapper aBusinessObject, BoundRole aRole, String aRuleID) throws StorageException {
		return remove(new Object[] { aGroup == null ? null : securityId(aGroup),
			aBusinessObject == null ? null : objectId(aBusinessObject),
			aRole == null ? null : securityId(aRole), aRuleID });
    }

    /**
	 * Removes an entry from a {@link BoundedRole#ROLE_ASSIGNMENT_OBJECT_NAME} from the database.
	 * The parameter must NOT be <code>null</code>.
	 *
	 * @param roleAssignment
	 *        The {@link BoundedRole#ROLE_ASSIGNMENT_OBJECT_NAME assignment} to remove.
	 * @return the amount of entries that have been deleted from the database
	 * @throws StorageException
	 *         if some error occurs while requesting the database
	 */
	public int remove(KnowledgeItem/* <hasRole> */ roleAssignment) throws StorageException {
		ensureRoleAssignment(roleAssignment);
        try {
			return remove(new Object[] {
				objectId(roleAssignment.getReferencedKey(BoundedRole.ATTRIBUTE_OWNER)),
				objectId(roleAssignment.getReferencedKey(BoundedRole.ATTRIBUTE_OBJECT)),
				objectId(roleAssignment.getReferencedKey(BoundedRole.ATTRIBUTE_ROLE)),
				REASON_HAS_ROLE });
        }
        catch (Exception e) {
            throw new StorageException("Can't get necessary informations from the KA.", e);
        }
    }

    /**
     * Removes all entries with all business objects in the given collection.
     *
     * @param removedObjects
     *            a list of business objects to remove
     * @return the amount of entries that have been deleted from the database
     * @throws StorageException
     *             if some error occurs while requesting the database
     */
	public int removeObjects(Map<TLID, KnowledgeItem> removedObjects) throws StorageException {
        if (CollectionUtil.isEmptyOrNull(removedObjects)) return 0;
        int result = removeObjects(CollectionUtil.toList(removedObjects.keySet()));

        try {
			Object[] vector = new Object[4];
			for (Map.Entry<TLID, KnowledgeItem> entry : removedObjects.entrySet()) {
				KnowledgeItem value = entry.getValue();
				if (value.tTable().getName().equals(Group.OBJECT_NAME)) {
                    vector[0] = entry.getKey();
                    result += executor.remove(vector);
                }
            }
        }
        catch (SQLException e) {
            throw new StorageException("Error while requesting the database.", e);
        }
        return result;
    }

    /**
     * Removes all entries with all business objects in the given collection. The parameter
     * must NOT be <code>null</code> and must contain only business object IDs.
     *
     * @param aBusinessObjectIDList
     *            a list of business object IDs to remove
     * @return the amount of entries that have been deleted from the database
     * @throws StorageException
     *             if some error occurs while requesting the database
     */
	private int removeObjects(List<TLID> aBusinessObjectIDList) throws StorageException {
        // If the list is too big, it will be split into lists with a maximum length
        // of MAX_LIST_LENGTH to avoid too large SQL statements.
        int size = aBusinessObjectIDList.size();

        try {
            int  result = 0;
            long start  = System.currentTimeMillis();
            if (size > MAX_LIST_LENGTH) {
                // Help the DB by pre-sorting the IDs for the chunks
				Collections.sort(aBusinessObjectIDList);
                for (int i = 0, next; i < size; i = next) {
                    next = i + MAX_LIST_LENGTH;
                    if (next > size) {
                        next = size;
                    }
                    result += executor.removeObjects(aBusinessObjectIDList.subList(i, next));
                }
            }
            else {
                result = executor.removeObjects(aBusinessObjectIDList);
            }
            long delta = System.currentTimeMillis() - start;
            if (delta > 1000) {
                Logger.warn("Tried to remove " + size + " objects from storage, actually removed " + result + " lines in " + DebugHelper.getTime(delta),
                    new Exception("Stacktrace for removeObjects"), SecurityStorage.class);
            }
            return result;
        }
        catch (SQLException e) {
            throw new StorageException("Error while requesting the database.", e);
        }
    }



    // Update

    /**
	 * Activates the security storage (starts the auto update function).
	 * 
	 * @see #shutDown()
	 */
	public void startUp(AccessManager accessManager) {
		this.accessManager = accessManager;
        ClusterManager cm = ClusterManager.getInstance();
		cm.addClusterMessageListener(_clusterManagerListener);

        Boolean value = cm.getLatestUnconfirmedValue(PROPERTY_AUTOUPDATE);
        if (value == null) {
            autoUpdate = true;
            cm.setValue(PROPERTY_AUTOUPDATE, Boolean.TRUE);
        }
        else {
            autoUpdate = value.booleanValue();
        }

        try {
            value = cm.getConfirmedValue(PROPERTY_REBUILDING);
            if (value == null) {
                rebuildFlag = Boolean.FALSE;
                cm.setValue(PROPERTY_REBUILDING, Boolean.FALSE);
            }
            else {
                rebuildFlag = value;
            }
        }
        catch (PendingChangeException e) {
            rebuildFlag = null;
        }
    }

	/**
	 * Shuts the {@link SecurityStorage} down.
	 * <p>
	 * Has to be called when this instance is no longer needed.
	 * </p>
	 * 
	 * @see #startUp(AccessManager)
	 */
	public void shutDown() {
		ClusterManager.getInstance().removeClusterMessageListener(_clusterManagerListener);
	}

    /**
     * Checks whether the security storage is empty (has no security entries).
     *
     * @return <code>true</code>, if the security storage has no security entries,
     *         <code>false</code> otherwise
     * @throws StorageException
     *             if some error occurs while requesting the database
     */
    public boolean isEmpty() throws StorageException {
        try {
            return executor.isEmpty();
        }
        catch (SQLException e) {
            throw new StorageException("Error while requesting the database.", e);
        }
    }


    /**
     * Checks whether the security storage may be dirty and should be reloaded.
     *
     * @return <code>true</code>, if the security storage may be dirty (is empty or has
     *         the dirty flag set), <code>false</code> otherwise
     */
    public boolean isDirty() {
        try {
            return isEmpty() || hasRole(DIRTY_FLAG);
        }
        catch (Exception e) {
            Logger.warn("Failed to read dirty flag from security storage.", e, SecurityStorage.class);
            return true;
        }
    }


    /**
     * Sets the dirty state of the security storage which signals that the security storage
     * may be invalid and should be reloaded.
     *
     * @param dirty
     *        set (<code>true</code>) or remove (<code>false</code>) the dirty flag
     */
    protected void setDirty(boolean dirty) {
        SimpleCommitHandler committer = new SimpleCommitHandler(ConnectionPoolRegistry.getDefaultConnectionPool());
        committer.begin();
        try {
            begin(committer);
            if (dirty) {
                insert(DIRTY_FLAG);
            }
            else {
                remove(DIRTY_FLAG);
            }
            if (!committer.commit()) {
                Logger.warn("Failed to insert dirty flag into security storage.", SecurityStorage.class);
            }
        }
        catch (Exception e) {
            Logger.warn("Failed to insert dirty flag into security storage.", e, SecurityStorage.class);
            try {
                committer.rollback();
            }
            catch (SQLException ex) {
                Logger.error("Failed to rollback.", ex, SecurityStorage.class);
            }
        }
        finally {
            committer.close();
        }
    }


    /**
     * Clears all entries in this storage.
     *
     * @throws StorageException
     *             if some error occurs while requesting the database
     */
    protected void clearStorage() throws StorageException {
        try {
            executor.clearStorage();
        }
        catch (SQLException e) {
            throw new StorageException("Error while clearing the database.", e);
        }
    }



    /**
     * Clears and refreshes this storage by recomputing all roles from scratch.
     *
     * @throws StorageException
     *             if some error occurs while requesting the database
     */
    private void resetStorage() throws StorageException {
		StopWatch sw = StopWatch.createStartedWatch();
        Logger.info("Rebuilding security storage...", SecurityStorage.class);
        SimpleCommitHandler committer = new SimpleCommitHandler(ConnectionPoolRegistry.getDefaultConnectionPool());
        try {
            Logger.info("Clearing storage...", SecurityStorage.class);
            committer.begin();
            begin(committer);
            clearStorage();
            committer.commit();
            committer.close();

            Logger.info("Rebuilding storage...", SecurityStorage.class);
            setDirty(true);
            committer.begin();
            begin(committer);
            computeRoles();
            committer.commit();
            committer.close();

            Logger.info("Optimizing storage...", SecurityStorage.class);
            optimize();
            setDirty(false);
            if (!autoUpdate && !isEmpty()) setDirty(true);
        }
        catch (SQLException e) {
			Logger.error("Failed to commit changes after " + sw, e, SecurityStorage.class);
            throw new StorageException("Failed to commit changes", e);
        }
        catch (StorageException e) {
			Logger.error("Failed to rebuilt security storage after " + sw, e, SecurityStorage.class);
            throw e;
        }
        finally {
            committer.close();
        }
		Logger.info("Security storage was rebuilt successfully in " + sw, SecurityStorage.class);
    }



    /**
     * Creates the database entries with {@code hasRole} reason. Subclasses may extend this method
     * to create further entries. This method requires that the table is empty.
     *
     * @throws StorageException
     *             if some error occurs while requesting the database
     */
    private void computeRoles() throws StorageException {
        if (disableIndex) {
            Logger.info("Disabling database index...", SecurityStorage.class);
            try {
                executor.disableIndex();
            }
            catch (SQLException e) {
                throw new StorageException(e);
            }
        }
        try {
            Logger.info("Computing entries...", SecurityStorage.class);
            doComputeRoles();
            Logger.info("Computing of entries complete.", SecurityStorage.class);
        }
        finally {
            if (disableIndex) {
                Logger.info("Reenabling database index...", SecurityStorage.class);
                try {
                    executor.enableIndex();
                }
                catch (SQLException e) {
                    Logger.error("Failed to recreate database index.", e, SecurityStorage.class);
                }
            }
        }
    }



    /**
     * Creates the database entries with {@code hasRole} reason. Subclasses may extend this method
     * to create further entries. This method requires that the table is empty.
     *
     * @throws StorageException
     *             if some error occurs while requesting the database
     */
    protected void doComputeRoles() throws StorageException {
        Logger.info("Computing direct roles...", SecurityStorage.class);
		StopWatch sw = StopWatch.createStartedWatch();
        int counterEntries = 0;
        KnowledgeBase theKB = PersistencyLayer.getKnowledgeBase();
		for (KnowledgeObject association : theKB.getAllKnowledgeObjects(BoundedRole.ROLE_ASSIGNMENT_OBJECT_NAME)) {
			if (insert(association))
				counterEntries++;

		}
		Logger.info("Done in " + sw + ". Computed entries: " + counterEntries + ".", SecurityStorage.class);
    }



    /**
	 * Updates the security storage, if {@link #isAutoUpdate()} is enabled.
	 *
	 * @param aChangesInformation
	 *        an Object containing all change informations needed for updates
	 * @throws StorageException
	 *         if some error occurs while requesting the database
	 */
	public final void updateSecurity(Object aChangesInformation) throws StorageException {
		if (autoUpdate)
			internalUpdateSecurity(aChangesInformation);
    }

    /**
	 * Updates the security storage. This is a hook for subclasses which may extend this method to
	 * make updates.
	 *
	 * @param aChangesInformation
	 *        an Object containing all change informations needed by subclasses for updates
	 * @throws StorageException
	 *         if some error occurs while requesting the database
	 */
	protected void internalUpdateSecurity(Object aChangesInformation) throws StorageException {
        // Nothing to do here
    }



    /**
     * Analyzes / optimizes the table for faster access.
     *
     * @throws StorageException
     *             if some error occurs while requesting the database
     */
    protected void optimize() throws StorageException {
        try {
            executor.optimize();
        }
        catch (SQLException e) {
            throw new StorageException("Unable to analyze / optimize the database.", e);
        }
    }



    /**
     * Checks whether the security storage is currently rebuilding its entries.
     * If this method returns <code>true</code>, this implies that the storage is not
     * valid at this time and may return less roles than expected (never more!).
     *
     * @return <code>true</code>, if the security storage is currently rebuilding its
     *         entries, false otherwise
     */
    public boolean isRebuilding() {
        // pending change will be answered with true
        return rebuildFlag == null ? true : rebuildFlag.booleanValue();
    }

    /**
     * Gets the enabled state of the automatic update function.
     *
     * @return the enabled state of the automatic update function
     */
    public boolean isAutoUpdate() {
        return autoUpdate;
    }

    /**
     * Switches the automatic update function on or off.
     *
     * @param autoUpdate
     *            the new state of the automatic update function.
     */
    public void setAutoUpdate(boolean autoUpdate) {
        this.autoUpdate = autoUpdate;
        ClusterManager.getInstance().setValue(PROPERTY_AUTOUPDATE, Boolean.valueOf(autoUpdate));
        if (!autoUpdate) setDirty(true);
    }



    /**
     * This method must be called before calling any write methods.
     *
     * <p>
     * Until the given handler commits or rolls back, the methods reading from this storage see the
     * uncommitted changes, if they are called in the current thread. Other threads see the committed
     * state.
     * </p>
     *
     * @param aHandler
     *            the commit handler to get committed by
     * @throws IllegalArgumentException
     *             when CommitHandler does not use a {@link PooledConnection} or called
     *             twice with different handler before commit()/rollback()
     */
    public void begin(CommitHandler aHandler) {
        executor.begin(aHandler);
    }

    @Override
	public String getName() {
        return this.getClass().getSimpleName();
    }

    @Override
	public String getDescription() {
        return "Stores all roles in the application";
    }

    @Override
	public boolean usesXMLProperties() {
        return false;
    }

	/**
	 * Whether the current interaction is the trigger of {@link #reload()}.
	 */
	public static boolean isCurrentReloadingThread() {
		return ThreadContextManager.getInteraction().get(RELOADING_THREAD);
	}

    /**
     * Resets the storage and computes all roles from scratch.
     */
    @Override
	public boolean reload() {
        ClusterManager cm = ClusterManager.getInstance();
        cm.refetch();
        if (isRebuilding()) {
            Logger.warn("Cannot rebuild security storage because the storage is already rebuilding.", SecurityStorage.class);
            return false;
        }
        try {
            try {
                cm.setValueIfUnchanged(PROPERTY_REBUILDING, Boolean.TRUE);
            }
            catch (PendingChangeException e) {
                Logger.warn("Cannot rebuild security storage because the storage is already rebuilding.", SecurityStorage.class);
                return false;
            }
            if (cm.isClusterMode()) Logger.info("Waiting for response from other cluster nodes...", SecurityStorage.class);
            cm.waitForConfirmation(PROPERTY_REBUILDING);
			InteractionContext interaction = ThreadContextManager.getInteraction();
			interaction.set(RELOADING_THREAD, true);
			try {
				resetStorage();
			} finally {
				interaction.reset(RELOADING_THREAD);
			}
            return true;
        }
        catch (Exception e) {
            Logger.error("Failed to reload security storage.", e, SecurityStorage.class);
            return false;
        }
        finally {
            cm.setValue(PROPERTY_REBUILDING, Boolean.FALSE);
        }
    }



    /**
     * The {@link SecurityStorageExecutor} executes SQL statements on the database. This class uses
     * no database specific performance tunings.
     *
     * @author <a href=mailto:CBR@top-logic.com>CBR</a>
     */
    public static class SecurityStorageExecutor extends ThreadLocalCommitable {

        /**
         * Creates a new {@link SecurityStorageExecutor}. Used internally only.
         *
         * @param connectionPool
         *            the prepared statement cache to use for read operations
         * @throws SQLException
         *             if the initialization of the storage fails
         */
        public SecurityStorageExecutor(ConnectionPool connectionPool) throws SQLException {
            super(connectionPool);
            
			String securityStorageTableRef = dbHelper.tableRef(SecurityStorage.TABLE_NAME);
			String attributeGroupColumnRef = dbHelper.columnRef(SecurityStorage.ATTRIBUTE_GROUP);
			String attributeRoleColumnRef = dbHelper.columnRef(SecurityStorage.ATTRIBUTE_ROLE);
			String attributeBusinessObjectColumnRef = dbHelper.columnRef(SecurityStorage.ATTRIBUTE_BUSINESS_OBJECT);
			String attributeReasonColumnRef = dbHelper.columnRef(SecurityStorage.ATTRIBUTE_REASON);

			SQL_HAS_ROLE_INFIX = "1 FROM " + securityStorageTableRef;
			SQL_REMOVE_PREFIX = "DELETE FROM " + securityStorageTableRef + updateHint();
			SQL_REMOVE_STATEMENT = SQL_REMOVE_PREFIX + " WHERE " + attributeGroupColumnRef + "=? AND "
				+ attributeBusinessObjectColumnRef + "=? AND " + attributeRoleColumnRef + "=? AND "
				+ attributeReasonColumnRef + "=?";
			SQL_REMOVE_OBJECTS_PART_1 =
				SQL_REMOVE_PREFIX + " WHERE " + attributeBusinessObjectColumnRef + " IN ";
			SQL_REMOVE_FOR_ALL_TARGETS_STATEMENT =
				SQL_REMOVE_PREFIX + " WHERE " + attributeBusinessObjectColumnRef + "=? AND "
					+ attributeRoleColumnRef + "=? AND " + attributeReasonColumnRef + "=?";
			SQL_REMOVE_REASONS =
					SQL_REMOVE_PREFIX + " WHERE " + attributeReasonColumnRef + " IN ";
			SQL_HAS_ROLE_FROM_COLLECTION_STATEMENT_PART_1 =
				SQL_HAS_ROLE_INFIX + " WHERE " + attributeGroupColumnRef + " IN ";
			SQL_INSERT_STATEMENT = "INSERT INTO " + securityStorageTableRef + updateHint() + " VALUES (?, ?, ?, ?)";
			SQL_GET_ROLES_PREFIX = SQL_SELECT_PREFIX + "DISTINCT " + attributeRoleColumnRef + " FROM "
				+ securityStorageTableRef;
			SQL_GET_REASONS_PREFIX = SQL_SELECT_PREFIX + "DISTINCT " + attributeReasonColumnRef + " FROM "
				+ securityStorageTableRef;
			SQL_GET_BUSINESS_OBJECTS_PREFIX =
				SQL_SELECT_PREFIX + "DISTINCT " + attributeBusinessObjectColumnRef + " FROM "
					+ securityStorageTableRef;
			SQL_GET_GROUPS_PREFIX = SQL_SELECT_PREFIX + "DISTINCT " + attributeGroupColumnRef + " FROM "
				+ securityStorageTableRef;
			SQL_GET_ENTRIES_PREFIX = SQL_SELECT_PREFIX + "DISTINCT " + attributeGroupColumnRef + ","
				+ attributeBusinessObjectColumnRef + "," + attributeRoleColumnRef + "," + attributeReasonColumnRef
				+ " FROM " + securityStorageTableRef;
			SQL_GET_GROUPS_BY_OBJECTS_PREFIX =
				"SELECT DISTINCT " + attributeBusinessObjectColumnRef + "," + attributeGroupColumnRef
					+ " FROM " + securityStorageTableRef;
			SQL_GET_ROLES_FROM_COLLECTION_STATEMENT_PART_1 =
				SQL_GET_ROLES_PREFIX + " WHERE " + attributeGroupColumnRef + " IN ";
			SQL_GET_BOS_FROM_COLLECTION_STATEMENT_PART_1 =
				SQL_GET_BUSINESS_OBJECTS_PREFIX + " WHERE " + attributeGroupColumnRef + " IN ";
			SQL_CREATE_DEFAULT_INDEX =
				"CREATE INDEX " + dbHelper.columnRef(SecurityStorage.DEFAULT_INDEX_NAME) + " ON "
					+ securityStorageTableRef +
					" (" + attributeBusinessObjectColumnRef + "," + attributeRoleColumnRef + ","
					+ attributeReasonColumnRef + ")";
			SQL_GET_BOS_FROM_COLLECTION_STATEMENT_PART_3 =
				" AND " + attributeBusinessObjectColumnRef + " IN ";
			SQL_GET_BOS_FROM_COLLECTION_STATEMENT_PART_2 =
				" AND " + attributeRoleColumnRef + " IN ";
			SQL_GET_ROLES_FROM_COLLECTION_STATEMENT_PART_2 =
				" AND " + attributeBusinessObjectColumnRef + " IN ";
			SQL_HAS_ROLE_FROM_COLLECTION_STATEMENT_PART_3 =
				" AND " + attributeRoleColumnRef + " IN ";
			SQL_HAS_ROLE_FROM_COLLECTION_STATEMENT_PART_2 =
				" AND " + attributeBusinessObjectColumnRef + " IN ";
        }

		/**
		 * Creates the WHERE part of a SQL statement. All parameters except {@code aBuffer} may be
		 * <code>null</code> to indicate that a result of all objects of this type is desired.
		 * 
		 * @param aBuffer
		 *        the {@link StringBuilder} to write the WHERE part into; must not be
		 *        <code>null</code>
		 * @param aVector
		 *        the parameter vector, must be of length 4 or <code>null</code>
		 */
		protected void appendWhereStatement(StringBuilder aBuffer, Object[] aVector) {
            if (aVector == null) return;
            int i = 0;
            if (aVector[0] != null) {
                aBuffer.append(i++ == 0 ? " WHERE " : " AND ");
				aBuffer.append(dbHelper.columnRef(ATTRIBUTE_GROUP)).append("=?");
            }
            if (aVector[1] != null) {
                aBuffer.append(i++ == 0 ? " WHERE " : " AND ");
				aBuffer.append(dbHelper.columnRef(ATTRIBUTE_BUSINESS_OBJECT)).append("=?");
            }
            if (aVector[2] != null) {
                aBuffer.append(i++ == 0 ? " WHERE " : " AND ");
				aBuffer.append(dbHelper.columnRef(ATTRIBUTE_ROLE)).append("=?");
            }
            if (aVector[3] != null) {
                aBuffer.append(i++ == 0 ? " WHERE " : " AND ");
				aBuffer.append(dbHelper.columnRef(ATTRIBUTE_REASON)).append("=?");
            }
        }

        /**
         * Checks the parameter array for valid values.
         *
         * @param aVector
         *            the parameter array to check
         * @throws SQLException
         *             if a parameter is not valid
         */
		protected void checkVector(Object[] aVector) throws SQLException {
            if (aVector == null) return;
            if (aVector.length != 4) {
                throw new SQLException("Illegal argument: The parameters vector must be null or of length 4.");
            }
        }

        /**
         * Checks the parameter array for valid values.
         *
         * @param aVector
         *            the parameter array to check
         * @throws SQLException
         *             if a parameter is not valid
         */
        protected void checkVectorNotNull(Object[] aVector) throws SQLException {
            if (aVector == null) return;
            if (aVector.length != 4) {
                throw new SQLException("Illegal argument: The parameters vector must be null or of length 4.");
            }
            for (int i = 0; i < aVector.length; i++) {
                if (aVector[i] == null) {
                    throw new SQLException("Illegal argument: The parameters must not be null.");
                }
            }
        }


        /** Maximum length of a string of the parameters. */
        public static final int MAX_LENGTH = 70;

        /* The SQL statements used by this class. */

        /** SQL keyword starting a select statement. */
        protected final String SQL_SELECT_PREFIX = "SELECT ";

        /**
         * SQL fragment selecting a constant from the security table, used to check for existing
         * rows.
         */
        protected final String SQL_HAS_ROLE_INFIX;

        /** SQL statement selecting all distinct roles, without conditions. */
        protected final String SQL_GET_ROLES_PREFIX;

        /** SQL statement selecting all distinct reasons, without conditions. */
        protected final String SQL_GET_REASONS_PREFIX;

        /** SQL statement selecting all distinct business objects, without conditions. */
        protected final String SQL_GET_BUSINESS_OBJECTS_PREFIX;

        /** SQL statement selecting all distinct groups, without conditions. */
        protected final String SQL_GET_GROUPS_PREFIX;

        /**
         * SQL statement selecting all distinct pairs of business object and group, without
         * conditions.
         */
        protected final String SQL_GET_GROUPS_BY_OBJECTS_PREFIX;

		/** Selection of all columns of the entries, see {@link #getEntries(Collection, Collection, Collection)}. */
		protected final String SQL_GET_ENTRIES_PREFIX;

        /** SQL statement deleting rows from the security table, without conditions. */
        protected final String SQL_REMOVE_PREFIX;

		/**
		 * SQL statement to insert rows into {@link SecurityStorage#TABLE_NAME}.
		 * 
		 * @see #SQL_INSERT_STATEMENT_PARAMETERS
		 */
        protected final String SQL_INSERT_STATEMENT;

		/**
		 * Number of parameters in {@link #SQL_INSERT_STATEMENT}.
		 * 
		 * @see #SQL_INSERT_STATEMENT
		 */
		protected final int SQL_INSERT_STATEMENT_PARAMETERS = 4;

		/**
		 * SQL statement to delete rows from{@link SecurityStorage#TABLE_NAME}.
		 * 
		 * @see #SQL_REMOVE_STATEMENT_PARAMETERS
		 */
        protected final String SQL_REMOVE_STATEMENT;
		/**
		 * Number of parameters in {@link #SQL_REMOVE_STATEMENT}.
		 * 
		 * @see #SQL_REMOVE_STATEMENT
		 */
        protected final int SQL_REMOVE_STATEMENT_PARAMETERS = 4;

        /**
         * SQL statement removing the rows for a business object, role and reason for all groups.
         */
        protected final String SQL_REMOVE_FOR_ALL_TARGETS_STATEMENT;

        /** SQL statement removing the rows of a set of business objects (the set is appended). */
        protected final String SQL_REMOVE_OBJECTS_PART_1;

		/** SQL statement to remove all rows with one of the given reasons. */
		protected final String SQL_REMOVE_REASONS;

        /**
         * First part of the SQL statement checking for a role from collections of groups, business
         * objects and roles, followed by the group set.
         */
        protected final String SQL_HAS_ROLE_FROM_COLLECTION_STATEMENT_PART_1;

        /**
         * Second part of the SQL statement checking for a role from collections, followed by the
         * business object set.
         */
        protected final String SQL_HAS_ROLE_FROM_COLLECTION_STATEMENT_PART_2;

        /**
         * Third part of the SQL statement checking for a role from collections, followed by the
         * role set.
         */
        protected final String SQL_HAS_ROLE_FROM_COLLECTION_STATEMENT_PART_3;

        /**
         * First part of the SQL statement retrieving the roles from collections of groups and
         * business objects, followed by the group set.
         */
        protected final String SQL_GET_ROLES_FROM_COLLECTION_STATEMENT_PART_1;

        /**
         * Second part of the SQL statement retrieving the roles from collections, followed by the
         * business object set.
         */
        protected final String SQL_GET_ROLES_FROM_COLLECTION_STATEMENT_PART_2;

        /**
         * First part of the SQL statement retrieving the business objects from collections of
         * groups, roles and business objects, followed by the group set.
         */
        protected final String SQL_GET_BOS_FROM_COLLECTION_STATEMENT_PART_1;

        /**
         * Second part of the SQL statement retrieving the business objects from collections,
         * followed by the role set.
         */
        protected final String SQL_GET_BOS_FROM_COLLECTION_STATEMENT_PART_2;

        /**
         * Third part of the SQL statement retrieving the business objects from collections,
         * followed by the business object set.
         */
        protected final String SQL_GET_BOS_FROM_COLLECTION_STATEMENT_PART_3;

        /** SQL statement creating the default index of the security table. */
        protected final String SQL_CREATE_DEFAULT_INDEX;

        /** Database specific hint appended to the table in update statements. */
        protected String updateHint() {
            return "";
        }

		/**
		 * Executes a statement reading from the security table.
		 *
		 * <p>
		 * While a transaction is open for the current thread, see {@link #begin(CommitHandler)}, the
		 * statement is executed in this transaction and sees its uncommitted changes. Otherwise, it
		 * sees the committed state. All reads of the security table must use this method.
		 * </p>
		 *
		 * @param sql
		 *        The statement to execute.
		 * @param params
		 *        The parameters of the statement, <code>null</code> for a statement without
		 *        parameters.
		 * @param extractor
		 *        Reads the result.
		 */
		protected final <T> T query(String sql, Object[] params, ResultExtractor<T> extractor) throws SQLException {
			CommitContext transaction = getWriteCacheIfExists();
			if (transaction == null) {
				return DBUtil.executeQuery(sql, params, extractor);
			}
			// Without retry: A retry would continue on a connection that lost the changes made before.
			return DBUtil.executeQuery(transaction.getConnection(), sql, params, extractor);
		}

		/**
		 * Whether there is a row matching the given vector.
		 *
		 * @param aVector
		 *        The search vector (group, business object, role, reason), <code>null</code>
		 *        entries match any value.
		 */
		public boolean hasRole(Object[] aVector) throws SQLException {
            checkVector(aVector);
			StringBuilder sb = new StringBuilder(1024);
			dbHelper.limitStart(sb, 1);
            sb.append(SQL_SELECT_PREFIX);
            dbHelper.limitColumns(sb, 1);
            sb.append(SQL_HAS_ROLE_INFIX);
            appendWhereStatement(sb, aVector);
            dbHelper.limitLast(sb, 1);
            return query(sb.toString(), nonNullStorageValues(aVector), ResultAsBoolean.INSTANCE).booleanValue();
        }

		/**
		 * The roles of all rows matching the given vector, except for deleted roles.
		 *
		 * @param aVector
		 *        The search vector (group, business object, role, reason), <code>null</code>
		 *        entries match any value.
		 */
		public List<BoundedRole> getRoles(Object[] aVector) throws SQLException {
            checkVector(aVector);
			StringBuilder sb = new StringBuilder(1024);
            sb.append(SQL_GET_ROLES_PREFIX);
            appendWhereStatement(sb, aVector);
			return existing(query(sb.toString(), nonNullStorageValues(aVector), ResultAsIdList.INSTANCE),
				BoundedRole::getInstance);
        }

		/** Whether there is a row with one of the given groups, business objects and roles. */
		public boolean hasRoleFromCollection(Collection<TLID> aGroupIDList, Collection<TLID> aBusinessObjectIDList,
				Collection<TLID> aRoleIDList) throws SQLException {
			StringBuilder sb = new StringBuilder(1024);
			dbHelper.limitStart(sb, 1);
            sb.append(SQL_SELECT_PREFIX);
            dbHelper.limitColumns(sb, 1);
            sb.append(SQL_HAS_ROLE_FROM_COLLECTION_STATEMENT_PART_1);
			dbHelper.literalSet(sb, DBType.ID, aGroupIDList);
            sb.append(SQL_HAS_ROLE_FROM_COLLECTION_STATEMENT_PART_2);
			dbHelper.literalSet(sb, DBType.ID, aBusinessObjectIDList);
            sb.append(SQL_HAS_ROLE_FROM_COLLECTION_STATEMENT_PART_3);
			dbHelper.literalSet(sb, DBType.ID, aRoleIDList);
            dbHelper.limitLast(sb, 1);
            return query(sb.toString(), null, ResultAsBoolean.INSTANCE).booleanValue();
        }

		/**
		 * Whether one of the given groups has one of the given roles on any business object.
		 *
		 * @see SecurityStorage#hasRoleOnAnyObject(Collection, Collection)
		 */
		public boolean hasRoleOnAnyObjectFromCollection(Collection<TLID> groupIDs, Collection<TLID> roleIDs)
				throws SQLException {
			StringBuilder sb = new StringBuilder(1024);
			dbHelper.limitStart(sb, 1);
			sb.append(SQL_SELECT_PREFIX);
			dbHelper.limitColumns(sb, 1);
			sb.append(SQL_HAS_ROLE_FROM_COLLECTION_STATEMENT_PART_1);
			dbHelper.literalSet(sb, DBType.ID, groupIDs);
			sb.append(SQL_HAS_ROLE_FROM_COLLECTION_STATEMENT_PART_3);
			dbHelper.literalSet(sb, DBType.ID, roleIDs);
			dbHelper.limitLast(sb, 1);
			return query(sb.toString(), null, ResultAsBoolean.INSTANCE).booleanValue();
		}

		/**
		 * The roles of all rows with one of the given groups and business objects, except for
		 * deleted roles.
		 */
		public List<BoundedRole> getRolesFromCollection(Collection<TLID> aGroupIDList,
				Collection<TLID> aBusinessObjectIDList) throws SQLException {
			StringBuilder sb = new StringBuilder(1024);
            sb.append(SQL_GET_ROLES_FROM_COLLECTION_STATEMENT_PART_1);
			dbHelper.literalSet(sb, DBType.ID, aGroupIDList);
            sb.append(SQL_GET_ROLES_FROM_COLLECTION_STATEMENT_PART_2);
			dbHelper.literalSet(sb, DBType.ID, aBusinessObjectIDList);
			return existing(query(sb.toString(), null, ResultAsIdList.INSTANCE), BoundedRole::getInstance);
        }

		/**
		 * The objects with the given identifiers, without those that no longer exist.
		 *
		 * @param resolver
		 *        Finds the object with an identifier, <code>null</code> if there is none.
		 */
		private static <T> List<T> existing(List<TLID> ids, Function<TLID, T> resolver) {
			List<T> result = new ArrayList<>(ids.size());
			for (TLID id : ids) {
				T object = resolver.apply(id);
				if (object != null) {
					result.add(object);
				}
			}
			return result;
		}

		/** The business objects of all rows with one of the given groups and roles. */
		public List<TLID> getBusinessObjectIdsFromCollection(Collection<TLID> aGroupIDList,
				Collection<TLID> aRoleIDList)
				throws SQLException {
			StringBuilder sb = new StringBuilder(1024);
            sb.append(SQL_GET_BOS_FROM_COLLECTION_STATEMENT_PART_1);
			dbHelper.literalSet(sb, DBType.ID, aGroupIDList);
            sb.append(SQL_GET_BOS_FROM_COLLECTION_STATEMENT_PART_2);
			dbHelper.literalSet(sb, DBType.ID, aRoleIDList);
			return query(sb.toString(), null, ResultAsIdList.INSTANCE);
        }

		/**
		 * The business objects of all rows with one of the given groups, roles and business
		 * objects.
		 *
		 * The given business objects are queried in chunks of the maximum set size of the database.
		 */
		public List<TLID> getBusinessObjectsIdsFromCollection(Collection<TLID> aGroupIDList,
				Collection<TLID> aRoleIDList, List<TLID> aBusinessObjectIDList) throws SQLException {
			List<TLID> result = null;
			int inSize = dbHelper.getMaxSetSize();
            int low  = 0;
            int high = inSize;
            int size = aBusinessObjectIDList.size();
			while (low < size) {
            	if (high > size) high = size;
            	StringBuffer sb = new StringBuffer(4096);
            	sb.append(SQL_GET_BOS_FROM_COLLECTION_STATEMENT_PART_1);
				dbHelper.literalSet(sb, DBType.ID, aGroupIDList);
            	sb.append(SQL_GET_BOS_FROM_COLLECTION_STATEMENT_PART_2);
				dbHelper.literalSet(sb, DBType.ID, aRoleIDList);
            	sb.append(SQL_GET_BOS_FROM_COLLECTION_STATEMENT_PART_3);
				dbHelper.literalSet(sb, DBType.ID, aBusinessObjectIDList.subList(low, high));
				List<TLID> partResult = query(sb.toString(), null, ResultAsIdList.INSTANCE);
            	if (result == null) {
            		result = partResult;
				} else {
            		result.addAll(partResult);
            	}
            	low = high;
            	high += inSize;
			}
			return result == null ? Collections.<TLID> emptyList() : result;
        }

		/**
		 * The entries of the storage matching the given restrictions.
		 *
		 * @see SecurityStorage#getEntries(Collection, Collection, Collection)
		 */
		public List<StorageEntry> getEntries(Collection<TLID> groupIDs, Collection<TLID> businessObjectIDs,
				Collection<TLID> roleIDs) throws SQLException {
			return queryEntries(groupIDs, businessObjectIDs, roleIDs, null);
		}

		/**
		 * The entries stored for the given reason on the given business objects.
		 *
		 * @see SecurityStorage#getEntriesOfReason(int, Collection)
		 */
		public List<StorageEntry> getEntriesOfReason(int reason, Collection<TLID> businessObjectIDs)
				throws SQLException {
			return queryEntries(null, businessObjectIDs, null, Integer.valueOf(reason));
		}

		/**
		 * The entries matching the given restrictions.
		 *
		 * The given business objects are queried in chunks of the maximum set size of the database.
		 */
		private List<StorageEntry> queryEntries(Collection<TLID> groupIDs, Collection<TLID> businessObjectIDs,
				Collection<TLID> roleIDs, Integer reason) throws SQLException {
			if (businessObjectIDs == null) {
				return query(entriesStatement(groupIDs, null, roleIDs, reason), null,
					SecurityStorageExecutor::readEntries);
			}
			// An object contained in two chunks would deliver its entries twice.
			List<TLID> objects = List.copyOf(Set.copyOf(businessObjectIDs));
			List<StorageEntry> result = new ArrayList<>();
			int chunkSize = dbHelper.getMaxSetSize();
			for (int low = 0; low < objects.size(); low += chunkSize) {
				List<TLID> chunk = objects.subList(low, Math.min(low + chunkSize, objects.size()));
				result.addAll(query(entriesStatement(groupIDs, chunk, roleIDs, reason), null,
					SecurityStorageExecutor::readEntries));
			}
			return result;
		}

		private String entriesStatement(Collection<TLID> groupIDs, Collection<TLID> businessObjectIDs,
				Collection<TLID> roleIDs, Integer reason) {
			StringBuilder sb = new StringBuilder(4096);
			sb.append(SQL_GET_ENTRIES_PREFIX);
			boolean where = appendRestriction(sb, ATTRIBUTE_GROUP, DBType.ID, groupIDs, false);
			where = appendRestriction(sb, ATTRIBUTE_BUSINESS_OBJECT, DBType.ID, businessObjectIDs, where);
			where = appendRestriction(sb, ATTRIBUTE_ROLE, DBType.ID, roleIDs, where);
			appendRestriction(sb, ATTRIBUTE_REASON, DBType.INT, reason == null ? null : List.of(reason), where);
			return sb.toString();
		}

		private static List<StorageEntry> readEntries(ResultSet result) throws SQLException {
			List<StorageEntry> entries = new ArrayList<>();
			while (result.next()) {
				entries.add(new StorageEntry(IdentifierUtil.getId(result, 1), IdentifierUtil.getId(result, 2),
					IdentifierUtil.getId(result, 3), result.getInt(4)));
			}
			return entries;
		}

		private boolean appendRestriction(StringBuilder sb, String column, DBType type, Collection<?> values,
				boolean where) {
			if (values == null) {
				return where;
			}
			sb.append(where ? " AND " : " WHERE ");
			sb.append(dbHelper.columnRef(column)).append(" IN ");
			dbHelper.literalSet(sb, type, values);
			return true;
		}

		/**
		 * The reasons of all rows matching the given vector.
		 *
		 * @param aVector
		 *        The search vector (group, business object, role, reason), <code>null</code>
		 *        entries match any value.
		 */
		public List<Integer> getReasons(Object[] aVector) throws SQLException {
            checkVector(aVector);
			StringBuilder sb = new StringBuilder(1024);
            sb.append(SQL_GET_REASONS_PREFIX);
            appendWhereStatement(sb, aVector);
			return query(sb.toString(), nonNullStorageValues(aVector), ResultAsIntList.INSTANCE);
        }

		/**
		 * The business objects of all rows matching the given vector.
		 *
		 * @param aVector
		 *        The search vector (group, business object, role, reason), <code>null</code>
		 *        entries match any value.
		 */
		public List<TLID> getBusinessObjectIds(Object[] aVector) throws SQLException {
            checkVector(aVector);
			StringBuilder sb = new StringBuilder(1024);
            sb.append(SQL_GET_BUSINESS_OBJECTS_PREFIX);
            appendWhereStatement(sb, aVector);
			return query(sb.toString(), nonNullStorageValues(aVector), ResultAsIdList.INSTANCE);
        }

		/**
		 * The groups of all rows matching the given vector, except for deleted groups.
		 *
		 * @param aVector
		 *        The search vector (group, business object, role, reason), <code>null</code>
		 *        entries match any value.
		 */
		public List<Group> getGroups(Object[] aVector) throws SQLException {
            checkVector(aVector);
			StringBuilder sb = new StringBuilder(1024);
            sb.append(SQL_GET_GROUPS_PREFIX);
            appendWhereStatement(sb, aVector);
			return existing(query(sb.toString(), nonNullStorageValues(aVector), ResultAsIdList.INSTANCE),
				Group::getInstance);
        }

        /**
         * This method provides an optimized {@link #getGroups(Object[])} for multiple objects
         * 
         * @param aVector      the partial vector to be extended by the given objects (the vector must contain already the role to request the groups) 
         * @param someObjects  the objects to request the groups
         * @return a {@link List} of {@link Group} for each {@link BoundObject}
         */
		public Map<TLID, List<Group>> getGroupsByObject(Object[] aVector, List<? extends BoundObject> someObjects)
				throws SQLException {
			return getGroupsByObject(aVector, someObjects, (object, group) -> {
				// Only the warning is logged.
			});
		}

		/**
		 * Variant of {@link #getGroupsByObject(Object[], List)} that also reports the rows whose group
		 * cannot be resolved.
		 *
		 * @param unresolved
		 *        Receives the identifiers of the object and of the group of each such row, after a
		 *        warning was logged for it.
		 */
		public Map<TLID, List<Group>> getGroupsByObject(Object[] aVector, List<? extends BoundObject> someObjects,
				BiConsumer<TLID, TLID> unresolved) throws SQLException {
            checkVector(aVector);
            Map<TLID, List<Group>> theResult = new HashMap<>();
			int inSize = dbHelper.getMaxSetSize();
            int low  = 0;
            int high = inSize;
            int size = someObjects.size();
			while (low < size) {
            	if (high > size) high = size;
				StringBuilder sb = new StringBuilder(4096);
            	sb.append(SQL_GET_GROUPS_BY_OBJECTS_PREFIX);
            	appendWhereStatement(sb, aVector);
            	sb.append(" AND ");
				sb.append(dbHelper.columnRef(ATTRIBUTE_BUSINESS_OBJECT)).append(" in (");
            	boolean isInner = false;
            	for (Iterator<? extends BoundObject> theIt = someObjects.subList(low, high).iterator(); theIt.hasNext();) {
            		if (isInner) sb.append(','); else isInner = true;
					dbHelper.literal(sb, DBType.ID, theIt.next().getID());
            	}
            	sb.append(')');
				theResult.putAll(
					query(sb.toString(), nonNullStorageValues(aVector),
						new ResultAsMapFromStringToWrapperList<>(Group.OBJECT_NAME, Group.class) {
							@Override
							protected void handleUnresolved(TLID keyId, TLID valueId) {
								super.handleUnresolved(keyId, valueId);
								unresolved.accept(keyId, valueId);
							}
						}));
            	low  += inSize;
            	high += inSize;
            }
			return theResult;
        }

		/**
		 * Inserts given vector and ignores duplicate.
		 * 
		 * @see #multiInsertIgnore(List)
		 */
        public boolean insertIgnore(Object[] aVector) throws SQLException {
            checkVectorNotNull(aVector);
            Connection writeConnection = getWriteConnection();
			Object[] storageValues = storageValues(aVector);
			DBUtil.executeUpdate(writeConnection, SQL_REMOVE_STATEMENT, storageValues);
			return DBUtil.executeUpdate(writeConnection, SQL_INSERT_STATEMENT, storageValues) > 0;
        }

		/**
		 * Inserts all vectors and ignores duplicates.
		 * 
		 * @see #insertIgnore(Object[])
		 */
        public int multiInsertIgnore(List<Object[]> vectors) throws SQLException {
        	Connection writeConnection = getWriteCache().getConnection();
			int maxBatchLength =
				dbHelper.getMaxBatchSize(Math.min(SQL_INSERT_STATEMENT_PARAMETERS, SQL_REMOVE_STATEMENT_PARAMETERS));
			try (PreparedStatement pstmDel = writeConnection.prepareStatement(SQL_REMOVE_STATEMENT);
					PreparedStatement pstmIns = writeConnection.prepareStatement(SQL_INSERT_STATEMENT)) {
                int result = 0, counter = 0;
                for (Object[] vector : vectors) {
                    if (vector == null) continue;
                    checkVectorNotNull(vector);
					Object[] storageValues = storageValues(vector);
					DBUtil.setVector(pstmDel, storageValues);
                    pstmDel.addBatch();
					DBUtil.setVector(pstmIns, storageValues);
                    pstmIns.addBatch();
                    counter++;
					if (counter >= maxBatchLength) {
                        pstmDel.executeBatch();
                        result += ArrayUtil.sum(pstmIns.executeBatch());
                        counter = 0;
                    }
                }
                if (counter > 0) {
                    pstmDel.executeBatch();
                    result += ArrayUtil.sum(pstmIns.executeBatch());
                }
                return result;
            }
        }

        /**
         * Inserts the given vectors as rows into the security table.
         *
         * @return The number of inserted rows.
         */
        public int multiInsert(List<Object[]> vectors) throws SQLException {
        	Connection writeConnection = getWriteCache().getConnection();
			try (PreparedStatement pstm = writeConnection.prepareStatement(SQL_INSERT_STATEMENT)) {
				int maxBatchLength = dbHelper.getMaxBatchSize(SQL_INSERT_STATEMENT_PARAMETERS);
                int result = 0, counter = 0;
                for (Object[] vector : vectors) {
                    if (vector == null) continue;
                    checkVectorNotNull(vector);
					DBUtil.setVector(pstm, storageValues(vector));
                    pstm.addBatch();
                    counter++;
					if (counter >= maxBatchLength) {
                        result += ArrayUtil.sum(pstm.executeBatch());
                        counter = 0;
                    }
                }
                if (counter > 0) {
                    result += ArrayUtil.sum(pstm.executeBatch());
                }
                return result;
            }
        }

        /**
         * Deletes the rows given as vectors from the security table.
         *
         * @return The number of deleted rows.
         */
        public int multiDelete(List<Object[]> vectors) throws SQLException {
            Connection writeConnection = getWriteCache().getConnection();
			try (PreparedStatement pstm = writeConnection.prepareStatement(SQL_REMOVE_STATEMENT)) {
				int maxBatchLength = dbHelper.getMaxBatchSize(SQL_REMOVE_STATEMENT_PARAMETERS);
                int result = 0, counter = 0;
                for (Object[] vector : vectors) {
                    if (vector == null) continue;
                    checkVectorNotNull(vector);
					DBUtil.setVector(pstm, storageValues(vector));
                    pstm.addBatch();
                    counter++;
					if (counter >= maxBatchLength) {
                        result += ArrayUtil.sum(pstm.executeBatch());
                        counter = 0;
                    }
                }
                if (counter > 0) {
                    result += ArrayUtil.sum(pstm.executeBatch());
                }
                return result;
            }
        }

        /**
         * Drops all indices of the security table.
         *
         * @return The dropped indices.
         * @see #enableIndex()
         */
        public Collection<DBIndex> disableIndex() throws SQLException {
            Connection writeConnection = getWriteConnection();
            DBTable table = new SchemaExtraction(writeConnection.getMetaData(), dbHelper).addTable(DBSchemaFactory.createDBSchema(), SecurityStorage.TABLE_NAME);
            Collection<DBIndex> indices = table.getIndices();
            for (DBIndex index : indices) {
				String dropSQL = dbHelper.dropIndex(index.getDBName(), SecurityStorage.TABLE_NAME);
				DBUtil.executeUpdate(writeConnection, dropSQL);
            }
            return indices;
        }

        /**
         * Creates the default index of the security table.
         *
         * @see #disableIndex()
         */
        public void enableIndex() throws SQLException {
            DBUtil.executeUpdate(getWriteConnection(), SQL_CREATE_DEFAULT_INDEX);
        }

		/**
		 * Removes all rows matching the given vector.
		 *
		 * @param aVector
		 *        The search vector (group, business object, role, reason), <code>null</code>
		 *        entries match any value.
		 * @return The number of removed rows.
		 */
		public int remove(Object[] aVector) throws SQLException {
            checkVector(aVector);
			StringBuilder sb = new StringBuilder(1024);
            sb.append(SQL_REMOVE_PREFIX);
            appendWhereStatement(sb, aVector);
            return DBUtil.executeUpdate(getWriteConnection(), sb.toString(), nonNullStorageValues(aVector));
        }

		/**
		 * Removes the rows with the business object, role and reason of the given vector for all
		 * groups.
		 *
		 * @param aVector
		 *        The search vector (group, business object, role, reason), <code>null</code>
		 *        entries match any value.
		 * @return The number of removed rows.
		 */
		public int removeForAllTargets(Object[] aVector) throws SQLException {
            checkVector(aVector);
            return DBUtil.executeUpdate(getWriteConnection(), SQL_REMOVE_FOR_ALL_TARGETS_STATEMENT, nonNullStorageValues(aVector));
        }

		/**
		 * Removes all rows of the given business objects.
		 *
		 * @return The number of removed rows.
		 */
		public int removeObjects(Collection<TLID> aBusinessObjectIDList) throws SQLException {
			StringBuilder sb = new StringBuilder(1024);
            sb.append(SQL_REMOVE_OBJECTS_PART_1);
			dbHelper.literalSet(sb, DBType.ID, aBusinessObjectIDList);
            return DBUtil.executeUpdate(getWriteConnection(), sb.toString());
        }

        /** Whether the security table is empty. */
        public boolean isEmpty() throws SQLException {
			StringBuilder sb = new StringBuilder(1024);
			dbHelper.limitStart(sb, 1);
            sb.append(SQL_SELECT_PREFIX);
            dbHelper.limitColumns(sb, 1);
            sb.append(SQL_HAS_ROLE_INFIX);
            dbHelper.limitLast(sb, 1);
            return !query(sb.toString(), null, ResultAsBoolean.INSTANCE).booleanValue();
        }

        /** Removes all rows from the security table. */
        public void clearStorage() throws SQLException {
            DBUtil.executeUpdate(getWriteConnection(), SQL_REMOVE_PREFIX);
        }

        /** Analyzes the security table to optimize database access. */
        public void optimize() throws SQLException {
            PooledConnection statementCache = this.borrowWriteConnection();
            try {
				try (Statement stm = statementCache.createStatement()) {
                    dbHelper.analyzeTable(stm, SecurityStorage.TABLE_NAME);
                }
            } finally {
                this.releaseWriteConnection(statementCache);
            }
        }

		/**
		 * Removes all entries stored for the given reasons.
		 * 
		 * @return Number of removed rows.
		 */
		public int removeReasons(Iterator<Integer> reasons) throws SQLException {
			StringBuilder sb = new StringBuilder(1024);
			sb.append(SQL_REMOVE_REASONS);
			dbHelper.literalSet(sb, DBType.INT, reasons);
			return DBUtil.executeUpdate(getWriteConnection(), sb.toString());
		}

		/**
		 * Converts {@link TLID} objects in the given vector to their storage values.
		 */
		protected static Object[] storageValues(Object[] aVector) {
			if (aVector == null) {
				return null;
			}

			Object[] result = new Object[aVector.length];
			for (int i = 0; i < aVector.length; i++) {
				Object value = aVector[i];
				result[i] = storageValue(value);
			}
			return result;
		}

    }

	/** The value identifying the given object in the security storage. */
	protected static Object securityId(BoundObject obj) {
		return storageValue(obj.getID());
	}

	/** The value identifying the given role in the security storage. */
	protected static Object securityId(BoundRole obj) {
		return storageValue(obj.getID());
	}

	/** The value identifying the given business object in the security storage. */
	protected static Object objectId(TLObject obj) {
		return storageValue(KBUtils.getWrappedObjectName(obj));
	}

	/** The value identifying the business object with the given key in the security storage. */
	protected static Object objectId(ObjectKey obj) {
		return storageValue(obj.getObjectName());
	}

    /**
     * Copies the given array to a new one, skipping <code>null</code> values.
     */
	protected static Object[] nonNullStorageValues(Object[] aVector) {
        if (aVector == null) {
        	return null;
        }
        
		int resultSize = 0;
		for (Object value : aVector) {
			if (value != null) {
				resultSize++;
			}
		}
		
		Object[] result = new Object[resultSize];
		int pos = 0;
		for (Object value : aVector) {
			if (value != null) {
				result[pos++] = storageValue(value);
			}
        }
        return result;
    }

	/**
	 * Converts the given value to its storage value.
	 */
	protected static Object storageValue(Object value) {
		if (value instanceof TLID) {
			TLID id = (TLID) value;
			return storageValue(id);
		} else {
			return value;
		}
	}

	/**
	 * Converts the given identifier to its storage value.
	 */
	protected static Object storageValue(TLID id) {
		return id.toStorageValue();
	}

}
