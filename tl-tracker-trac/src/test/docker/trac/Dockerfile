# SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
#
# SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
#
# A Trac with its XML-RPC interface (plugin TracXMLRPC) for the tests of tl-tracker-trac: one
# environment served by tracd on port 8000, the XML-RPC interface below /login/rpc behind HTTP basic
# authentication, the components alpha and beta, and the users of setup.sh. Trac has no official
# image. This one is built from the pinned base image, the pinned Trac and Python packages, and a
# pinned revision of the plugin, which trac-hacks.org publishes in its Subversion repository only.

ARG PYTHON_IMAGE=python:3.11-slim-bookworm@sha256:ef56ae98435cc40d8a27020b0b32a9941515acd5840f0fba34858bb34dd362d1

FROM ${PYTHON_IMAGE} AS plugin
# The revision of the trunk of the XmlRpcPlugin (TracXMLRPC 1.2.0, for Python 3 and Trac 1.6).
ARG XMLRPC_REVISION=18657
RUN apt-get update \
	&& apt-get install -y --no-install-recommends subversion ca-certificates \
	&& rm -rf /var/lib/apt/lists/* \
	&& svn export -q -r "${XMLRPC_REVISION}" https://trac-hacks.org/svn/xmlrpcplugin/trunk /plugin

FROM ${PYTHON_IMAGE}
ARG TRAC_VERSION=1.6
COPY --from=plugin /plugin /tmp/xmlrpcplugin
RUN pip install --no-cache-dir \
		"Trac==${TRAC_VERSION}" Jinja2==3.1.4 MarkupSafe==2.1.5 setuptools==79.0.1 \
	&& pip install --no-cache-dir --no-deps --no-build-isolation /tmp/xmlrpcplugin \
	&& rm -rf /tmp/xmlrpcplugin
COPY setup.sh /usr/local/bin/trac-setup.sh
RUN sh /usr/local/bin/trac-setup.sh
EXPOSE 8000
CMD ["tracd", "--port", "8000", "--single-env", "--basic-auth=*,/trac/htpasswd,trac", "/trac/env"]
