## Kotlin files and packages

- Prefer one top-level non-private class, interface, object or enum per Kotlin file.
- Name the file after its primary declaration.
- Group related types in the same package when they share a responsibility.
- Keep private implementation details alongside their owner.
- Keep sealed hierarchy variants nested within their parent when appropriate.
- Organize packages by feature and responsibility. Avoid creating subpackages solely to separate declaration types.

## KDoc

- Write KDoc for public classes, functions, and enums, except for `override` members and `@Composable` functions.
- Skip KDoc for all `@Composable` functions, including screens, components, and previews.
- Always a multi-line block (`/**` on its own line, ` * text`, ` */`), even when the text is a single line. Don't use the one-line `/** text */` form.
- No period at the end of the KDoc text, including tag descriptions.
- Enums: KDoc on the class and on every entry.
- For data classes, document every property with an `@property` tag.
- For functions, document every parameter with an `@param` tag. Add an `@return` tag only when the return type is not `Unit`.
- Keep `@property`, `@param`, and `@return` descriptions concise; prefer short lines.
