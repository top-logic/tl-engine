/*
 * SPDX-FileCopyrightText: 2004 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.tool.boundsec.compound;

import java.util.Collection;
import java.util.Collections;
import java.util.Iterator;

import com.top_logic.basic.Logger;
import com.top_logic.basic.config.ApplicationConfig;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.annotation.defaults.BooleanDefault;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.mig.html.layout.ComponentName;
import com.top_logic.mig.html.layout.LayoutComponent;
import com.top_logic.mig.html.layout.LayoutConstants;
import com.top_logic.mig.html.layout.LayoutContainer;
import com.top_logic.mig.html.layout.SubComponentConfig;
import com.top_logic.tool.boundsec.BoundCommandGroup;
import com.top_logic.tool.boundsec.BoundComponent;
import com.top_logic.tool.boundsec.BoundLayout;
import com.top_logic.tool.boundsec.SecurityConfiguration;
import com.top_logic.tool.boundsec.wrap.BoundedRole;
import com.top_logic.tool.boundsec.wrap.PersBoundComp;
import com.top_logic.tool.boundsec.wrap.SecurityComponentCache;

/**
 * A {@link CompoundSecurityLayout} provides a logical representation of a technical view.
 *
 * The structure the the parts of the layouts into logic groups as experienced
 * by the user. The structure of {@link BoundLayout}s is too fine-grained (has too many nesting
 * levels).
 * {@link CompoundSecurityLayout} allows to define the security for a group of components.
 *
 * @author    <a href="mailto:tsa@top-logic.com">Theo Sattler</a>
 *
 */
public class CompoundSecurityLayout extends BoundLayout {

	/**
	 * Configuration options for {@link CompoundSecurityLayout}.
	 */
	@TagName(Config.TAG_NAME)
	public interface Config extends BoundLayout.Config, SecurityConfiguration {

		/**
		 * @see SubComponentConfig#getComponents()
		 */
		String TAG_NAME = "securityLayout";

		@Override
		@ClassDefault(CompoundSecurityLayout.class)
		public Class<? extends LayoutComponent> getImplementationClass();

		/**
		 * Legacy option that is no longer evaluated.
		 */
		@Name(ATT_USE_DEFAULT_CHECKER)
		@BooleanDefault(false)
		// TODO: DELETE
		boolean getUseDefaultChecker();

		@Override
		@Mandatory
		ComponentName getName();
	}

	private static final String ATT_USE_DEFAULT_CHECKER = "useDefaultChecker";

    /** Flag if BoundHelper.getInstance().getDefaultObject() is used as current object(). */
    boolean useDefaultChecker;

    /** The Sum of the command groups of all children */
	private Collection<BoundCommandGroup> commandGroups;

    /**
     * Create a {@link CompoundSecurityLayout} from XML which is the default usage.
     */
    public CompoundSecurityLayout(InstantiationContext context, Config atts) throws ConfigurationException {
        super(context, atts);
        this.useDefaultChecker = atts.getUseDefaultChecker();
	}

	@Override
	public Config getConfig() {
		return (Config) super.getConfig();
	}

    /**
     * Collect the {@link BoundCommandGroup}s of the children
     *
     * @see com.top_logic.tool.boundsec.BoundLayout#getCommandGroups()
     */
    @Override
	public Collection<BoundCommandGroup> getCommandGroups() {
        if (this.commandGroups == null || this.commandGroups.isEmpty()) {
            return Collections.singletonList(this.getDefaultCommandGroup());
        } else {
            return this.commandGroups;
        }
    }

	@Override
	public ComponentName getSecurityId() {
		ComponentName configuredSecurityId = config().getSecurityId();
		if (configuredSecurityId != null) {
			return configuredSecurityId;
		}
		return super.getSecurityId();
	}

	private Config config() {
		return (Config) getConfig();
	}

    /**
     * This method looks up a command group by its id.
     * Only command groups registered at this component are taken into account.
     *
     * @return the command group with the given id, <code>null</code> otherwise.
     */
    public BoundCommandGroup getCommandGroupById(String aCommandGroupId) {
		Collection<BoundCommandGroup> theCommandGroups = getCommandGroups();
        if (theCommandGroups == null)
            return null;
		Iterator<BoundCommandGroup> theIt = theCommandGroups.iterator();
        while (theIt.hasNext()) {
			BoundCommandGroup theCG = theIt.next();
            if (theCG.getID().equals(aCommandGroupId))
                return theCG;
        }
        return null;
    }

    /**
     * Initialize the command groups with all the command groups of your children.
     */
    @Override
	protected void componentsResolved(InstantiationContext context) {
        super.componentsResolved(context);

        // Note: Must call super to explicitly store and distribute value.
		super.initPersBoundComp(lookupPersBoundComp(this));

        try {
            CompoundSecurityLayoutCommandGroupCollector theVisitor = createCommandgroupCollector();
            this.acceptVisitorRecursively(theVisitor);
            this.commandGroups = theVisitor.getCommandGroups();

            if (!useDefaultChecker) {
                LayoutComponent theMaster = this.getMaster();
                if (!(theMaster instanceof BoundComponent)) {
                    CompoundSecurityLayout thePL = CompoundSecurityLayout.getNearestCompoundLayout(this);
                    if (thePL != null) {
                        useDefaultChecker = thePL.useDefaultChecker;
                    }
                }
            }
        }
        catch (Exception e) {
			Logger.error("Unable to collect collect command groups.", e, CompoundSecurityLayout.class);
        }

        if (Logger.isDebugEnabled(this)) {
            Logger.debug(this.getName() + ": " + this.commandGroups, this);
        }
    }

	@Override
	public void initPersBoundComp(PersBoundComp persBoundComp) {
		// Drop ancestor configuration.
	}

	/**
	 * Searches for the {@link PersBoundComp} for the given {@link CompoundSecurityLayout}.
	 * 
	 * @param securityLayout
	 *        The {@link CompoundSecurityLayout} to get {@link PersBoundComp} for.
	 * 
	 * @return May be <code>null</code>, when there is no {@link PersBoundComp} for the given
	 *         {@link CompoundSecurityLayout}.
	 */
	private static PersBoundComp lookupPersBoundComp(CompoundSecurityLayout securityLayout) {
		ComponentName theSecID = securityLayout.getSecurityId();
		if (theSecID != null && !LayoutConstants.isSyntheticName(theSecID)) {
			PersBoundComp persBoundComp;
			try {
				persBoundComp = SecurityComponentCache.getSecurityComponent(theSecID);
			} catch (Exception e) {
				Logger.error("failed to setupPersBoundComp '" + theSecID + "'", e, SecurityComponentCache.class);
				return null;
			}
			if (persBoundComp != null) {
				return persBoundComp;
			}
			ComponentName delegateID = ((CompoundSecurityLayout.Config) securityLayout.getConfig()).getSecurityId();
			if (delegateID != null) {
				/* The component to delegate to may delegate itself to a different component. */
				LayoutComponent delegateComponent = securityLayout.getMainLayout().getComponentByName(delegateID);
				if (delegateComponent instanceof CompoundSecurityLayout delegateSecurityLayout) {
					return lookupPersBoundComp(delegateSecurityLayout);
				}
				Logger.error("Component to delegate to is no " + CompoundSecurityLayout.class.getSimpleName() + ": '"
						+ delegateComponent + "'",
					SecurityComponentCache.class);
			}
		}
		return null;
	}

    /**
     * Create a Visitor as configured by "security.layout.collector.name"
     */
    protected static synchronized CompoundSecurityLayoutCommandGroupCollector createCommandgroupCollector() throws ClassNotFoundException, InstantiationException, IllegalAccessException {
		com.top_logic.base.security.SecurityConfiguration securityConfiguration =
			ApplicationConfig.getInstance().getConfig(com.top_logic.base.security.SecurityConfiguration.class);
		PolymorphicConfiguration<? extends CompoundSecurityLayoutCommandGroupCollector> commandGroupCollector =
			securityConfiguration.getLayout().getCommandGroupCollector();
		return SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY.getInstance(commandGroupCollector);
    }

    /**
	 * Remove access to this component using the given {@link BoundCommandGroup} for a given
	 * {@link BoundedRole}.
	 *
	 * @param aGroup
	 *        The group to remove access for. If <code>null</code>, then any access for the role is
	 *        removed.
	 * @param aRole
	 *        The role to remove access for.
	 * @return true if something was actually removed.
	 */
    public boolean removeAccess (BoundCommandGroup aGroup, BoundedRole aRole) {
		PersBoundComp persBoundComp = getPersBoundComp();
		if (persBoundComp == null) {
			return false;
		}
		return persBoundComp.removeAccess(aGroup, aRole);
    }

    /**
     * Remove all access on this component.
     *
     * @return true when something was actually removed.
     */
    public boolean removeAllAccess() {
		PersBoundComp persBoundComp = getPersBoundComp();
		if (persBoundComp == null) {
			return false;
		}
		return persBoundComp.removeAllAccess();
    }

    /**
	 * Add access to this component using the given {@link BoundCommandGroup} for a given
	 * {@link BoundedRole}.
	 */
    public void addAccess (BoundCommandGroup aGroup, BoundedRole aRole) {
        PersBoundComp persBoundComp = getPersBoundComp();
 		if (persBoundComp == null) {
			return;
 		}
		persBoundComp.addAccess(aGroup, aRole);
    }

    /**
     * Find the nearest {@link CompoundSecurityLayout} above the given component.
     *
     * @param aComponent  the component to start the search from
     * @return the next {@link CompoundSecurityLayout} in the parent hierarchy.
     *         <code>null</code> if no {@link CompoundSecurityLayout} is found
     *                        or if the input was <code>null</code>.
     */
    public static CompoundSecurityLayout getNearestCompoundLayout(LayoutComponent aComponent) {
        LayoutComponent theComponent = aComponent;
        while (theComponent != null) {
            theComponent = theComponent.getParent();

            if (theComponent instanceof CompoundSecurityLayout) {
                return (CompoundSecurityLayout) theComponent;
            }
        }
        if (aComponent.openedAsDialog()) {
            return getNearestCompoundLayout(aComponent.getDialogParent());
        }
        return null;
    }

    /**
     * Returns the next visible {@link CompoundSecurityLayout} below {@code aComponent}.
     *
     * The search is recursively, depth first.
     *
     * If {@code aComponent} is a {@link CompoundSecurityLayout}, the next inner {@link
     * CompoundSecurityLayout} is returned. This implies that {@code aComponent} must be {@link
     * LayoutContainer} as only those can have children.
     *
     * @param aComponent the component to examine. If {@code aComponent} is not visible, null is
     *        returned.
     * @return a visible {@link CompoundSecurityLayout} which is a visible, recursive child of
     *         {@code aComponent} or null, if no such {@link CompoundSecurityLayout} exists.
     */
    public static CompoundSecurityLayout getNextVisibleChildCompoundLayout(LayoutComponent aComponent) {
        if (  aComponent == null || !aComponent.isVisible() ||
            !(aComponent instanceof LayoutContainer)) {
            return null;
        }

        LayoutContainer theLayout = (LayoutContainer)aComponent;
		for (LayoutComponent theChild : theLayout.getChildList()) {
            if(theChild.isVisible()){
                if(theChild instanceof CompoundSecurityLayout){
                    return (CompoundSecurityLayout) theChild;
                }
                CompoundSecurityLayout theResult = getNextVisibleChildCompoundLayout(theChild);
                if(theResult != null) {
                    return theResult;
                }
            }
        }
        return null;
    }

}
