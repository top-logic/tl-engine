#!/usr/bin/env python3
# SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
#
# SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
"""Trims an OpenAPI description to the operations a generated client uses.

The result keeps the description as it is - info, servers, security, tags - but only the listed
operations (the other methods of their paths are dropped) and the parts they refer to,
transitively: schemas, parameters, responses, request bodies, headers and examples. Nothing in them
is rewritten, except by the corrections given. The description is one of OpenAPI 3 (parts in
"components") or of Swagger 2 (parts in "definitions", "parameters" and "responses").

Usage (from the module of the client, see the article issue-trackers of tl-tracker, section
"Updating the generated clients"):

    python3 ../tools/trim-openapi.py <original.json> <trimmed.json> <operations.txt> [<corrections.json>]

The operations file lists one operation per line: its operationId (e.g. repos/get), or its method
and path (e.g. GET /rest/api/2/issue/{issueIdOrKey}) for a description whose operationIds are not
unique. Empty lines and lines starting with # are ignored.

The optional corrections file changes the original where the generated client could not work with it:
a JSON list of objects with "pointer" (a JSON pointer, RFC 6901, into the original), "value" (the
value at the pointer: replacing the value there, adding a member to an object, or appending to a
list at its length; without "value", what is at the pointer is removed) and "reason" (why). A
pointer that does not fit the original stops the tool, so a correction whose place a newer original
moved is noticed.
"""

import json
import sys

METHODS = ("get", "put", "post", "delete", "options", "head", "patch", "trace")
REF = "$ref"
# The containers of the parts others refer to.
COMPONENTS = "components"
SWAGGER_2 = ("definitions", "parameters", "responses")
SECURITY = "securitySchemes"


def refs(node, found):
    """Collects the $ref values below the given node."""
    if isinstance(node, dict):
        for key, value in node.items():
            if key == REF and isinstance(value, str):
                found.add(value)
            else:
                refs(value, found)
    elif isinstance(node, list):
        for value in node:
            refs(value, found)


def selectors(method, path, operation):
    """The names an operation is selected by in the operations file."""
    result = {method.upper() + " " + path}
    if "operationId" in operation:
        result.add(operation["operationId"])
    return result


def trim(description, operations):
    """The description with the given operations and the parts they refer to only."""
    paths = {}
    found = set()
    seen = set()
    for path, item in description["paths"].items():
        kept = {}
        for method, operation in item.items():
            if method not in METHODS:
                continue
            selected = selectors(method, path, operation) & operations
            if selected:
                kept[method] = operation
                seen.update(selected)
        if kept:
            for key, value in item.items():
                if key not in METHODS:
                    kept[key] = value
            paths[path] = kept
            refs(kept, found)
    missing = operations - seen
    if missing:
        sys.exit("Unknown operations: " + ", ".join(sorted(missing)))

    used = set()
    todo = list(found)
    while todo:
        ref = todo.pop()
        part = container(ref)
        if part in used:
            continue
        used.add(part)
        value = description
        for token in part:
            value = value[token]
        nested = set()
        refs(value, nested)
        todo.extend(nested)

    def kept_entries(path, entries):
        # In the order of the original.
        return {name: entry for name, entry in entries.items() if path + (name,) in used}

    result = {}
    for key, value in description.items():
        if key == "paths":
            result[key] = paths
        elif key == COMPONENTS:
            trimmed = {}
            for kind, entries in value.items():
                kept = entries if kind == SECURITY else kept_entries((key, kind), entries)
                if kept:
                    trimmed[kind] = kept
            result[key] = trimmed
        elif key in SWAGGER_2:
            result[key] = kept_entries((key,), value)
        elif key == "webhooks":
            # Not called by a client.
            continue
        else:
            result[key] = value
    return result


def container(ref):
    """The path of the part a reference names."""
    part = tuple(unescape(token) for token in ref[2:].split("/")) if ref.startswith("#/") else ()
    if (len(part) == 3 and part[0] == COMPONENTS) or (len(part) == 2 and part[0] in SWAGGER_2):
        return part
    sys.exit("Unsupported reference: " + ref)


def unescape(token):
    return token.replace("~1", "/").replace("~0", "~")


def correct(description, corrections):
    """Sets or removes the values at the pointers of the corrections."""
    for correction in corrections:
        pointer = correction["pointer"]
        if not pointer.startswith("/"):
            sys.exit("Invalid pointer: " + pointer)
        tokens = [unescape(token) for token in pointer[1:].split("/")]
        node = description
        for token in tokens[:-1]:
            node = step(node, token, pointer)
        last = tokens[-1]
        if "value" not in correction:
            step(node, last, pointer)
            del node[int(last) if isinstance(node, list) else last]
        elif isinstance(node, dict):
            node[last] = correction["value"]
        elif isinstance(node, list) and last.isdigit() and int(last) < len(node):
            node[int(last)] = correction["value"]
        elif isinstance(node, list) and last.isdigit() and int(last) == len(node):
            node.append(correction["value"])
        else:
            sys.exit("The original has no " + pointer)


def step(node, token, pointer):
    if isinstance(node, dict) and token in node:
        return node[token]
    if isinstance(node, list) and token.isdigit() and int(token) < len(node):
        return node[int(token)]
    sys.exit("The original has no " + pointer)


def read_operations(name):
    with open(name, encoding="utf-8") as file:
        lines = (line.strip() for line in file)
        return {line for line in lines if line and not line.startswith("#")}


def main():
    if len(sys.argv) not in (4, 5):
        sys.exit(__doc__)
    original, trimmed, operations = sys.argv[1:4]
    with open(original, encoding="utf-8") as file:
        description = json.load(file)
    if len(sys.argv) == 5:
        with open(sys.argv[4], encoding="utf-8") as file:
            correct(description, json.load(file))
    result = trim(description, read_operations(operations))
    with open(trimmed, "w", encoding="utf-8") as file:
        json.dump(result, file, indent=2, ensure_ascii=False)
        file.write("\n")


if __name__ == "__main__":
    main()
