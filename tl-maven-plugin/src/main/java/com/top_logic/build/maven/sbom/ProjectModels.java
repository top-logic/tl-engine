/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.build.maven.sbom;

import java.util.List;

import org.apache.maven.artifact.Artifact;
import org.apache.maven.artifact.repository.ArtifactRepository;
import org.apache.maven.execution.MavenSession;
import org.apache.maven.model.Model;
import org.apache.maven.model.building.ModelBuildingRequest;
import org.apache.maven.plugin.logging.Log;
import org.apache.maven.project.DefaultProjectBuildingRequest;
import org.apache.maven.project.MavenProject;
import org.apache.maven.project.ProjectBuilder;
import org.apache.maven.project.ProjectBuildingException;
import org.apache.maven.project.ProjectBuildingRequest;
import org.apache.maven.project.ProjectBuildingResult;

/**
 * Access to the project models of the dependencies of a module.
 */
public class ProjectModels {

	private final ProjectBuilder _projectBuilder;

	private final ProjectBuildingRequest _request;

	private final Log _log;

	/**
	 * Creates {@link ProjectModels}.
	 *
	 * @param repositories
	 *        The repositories to search for project models.
	 */
	public ProjectModels(ProjectBuilder projectBuilder, MavenSession session, List<ArtifactRepository> repositories,
			Log log) {
		_projectBuilder = projectBuilder;
		_log = log;
		_request = new DefaultProjectBuildingRequest(session.getProjectBuildingRequest())
			.setValidationLevel(ModelBuildingRequest.VALIDATION_LEVEL_MINIMAL)
			// We already have the relevant part of the dependency tree
			// Re-resolving risks including e.g. excluded artifacts
			.setResolveDependencies(false)
			// We don't care about plugin licensing
			.setProcessPlugins(false)
			.setRemoteRepositories(repositories);
	}

	/**
	 * The project model of the given dependency, <code>null</code> if it cannot be resolved.
	 */
	public Model resolve(Artifact dependency) {
		try {
			ProjectBuildingResult result = _projectBuilder.build(dependency, true, _request);
			MavenProject dependencyProject = result.getProject();
			if (dependencyProject == null) {
				_log.error("Cannot resolve POM of dependency '" + dependency + "': " + result.getProblems());
				return null;
			}
			return dependencyProject.getModel();
		} catch (ProjectBuildingException ex) {
			_log.error("Error while resolving POM of dependency '" + dependency + "': " + ex.getMessage());
			return null;
		}
	}

}
