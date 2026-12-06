Before starting any repository task, read this complete AGENTS.md and any applicable nested AGENTS.md files. If you cannot access them, stop and tell the user. Pass this requirement to any delegated agents.
Stay to your prompt. When encountering unrelated issues ask the user if they want this fixed.
Feel free to ask the user when you think that they misunderstand something.

**CODING**

Program using the SOLID principles and DRY principles.
Never combine multiple classes / records / enums into a single file.
Try to use descriptive names for methods and variables.

Ask the user in case you are unable to access IntellIJ MCP.

**MODULE HANDLING**

Make use of dependency handling where possible.
If an interface is used to communicate between modules, make sure every method has clear Javadocs.
Make sure every module has its own README.md file which is pointed to from the primary README.md.

**STRUCTURING**

Use a consistent naming convention for files, classes, and methods.
Organize code into logical modules and folders.
Do not reuse terms, (like putting ``ChatImageData`` in the ``chat`` folder, just call it ``ImageData``)

Ask the user if a naming convention is not made clear.

**TESTING**

Every new unit test should have a trait, namely:
[Trait ('TestID', 'VCS-UT-GLB-001')]
It should always be VCS-UT-. in this case GLB is a example abbreviation of the functionality being
tested, and 001 is
the number / id of the test within this functionality.

**COMITTING**

For significant rewrites, create and work on a dedicated branch before making changes; do not make the rewrite directly on the stable/main branch. Follow [GIT.md](GIT.md) for branch naming.

Commit often: as soon as a coherent change is complete and verified, commit it rather than waiting until the entire task is finished. Keep each commit atomic, focused on one logical operation, and independently understandable; avoid combining unrelated changes. Follow [GIT.md](GIT.md) for commit-message format.

