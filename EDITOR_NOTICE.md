# Built-in editor

The `editor` and `piecetable` modules are imported from
[lzhiyong/xedit-app](https://github.com/lzhiyong/xedit-app) (Apache License 2.0,
commit `4e44db15ad503cf70e3cba846f3a832e18ce2e4d`). Their source files keep their
original copyright and license headers. The Apache-2.0 license text is in
`licenses/xedit-LICENSE-Apache-2.0.txt`.

The `lsp` module is also from xedit-app (Apache-2.0). It uses
[Eclipse LSP4J](https://github.com/eclipse-lsp4j/lsp4j) 1.0.0, which is offered under
EPL-2.0 or the Eclipse Distribution License 1.0 (BSD-3-Clause); this fork uses it under
the EDL option. Its license text is in `lsp/LICENSE-lsp4j`.

The rest of this project is GPL-2.0-or-later. Apache-2.0 code is compatible with
GPL-3.0, so the combined work in this fork is distributed under GPL-3.0-or-later.
Replace the `LICENSE` file with the GPL-3.0 text before publishing builds.

The editor screen (`ui/screens/editor/`) is new code written for this fork.

## Test signing key

`app/editor-test.p12` is a throwaway key (password `android`) used only to sign test
builds of this fork, so that a new build can update the installed one. Do not use it
for anything you publish: generate your own release key for that.
