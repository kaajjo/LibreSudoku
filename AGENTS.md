# AGENTS.md

## General guidelines

- Follow existing conventions in the surrounding code.
- Refactor related code as needed to complete the task. Avoid unrelated formatting changes or restructuring.

## Kotlin files and packages

- Prefer one non-private top-level class, interface, object, or enum per Kotlin file.
- Name each file after its primary declaration.
- Group related types in the same package when they share a responsibility.
- Keep private implementation details alongside their owner.
- Prefer nesting sealed hierarchy variants within their parent when appropriate.
- Organize packages by feature and responsibility. Avoid creating subpackages solely to separate declaration types.

## KDoc

- Write KDoc for public classes, interfaces, objects, enums, and functions.
- Skip KDoc for overridden members and all `@Composable` functions, including screens, components, and previews.
- Describe the purpose, behavior, and relevant constraints of a declaration. Avoid merely restating its name or signature.
- Always use multi-line KDoc blocks, even for single-line descriptions. Do not use the `/** text */` form.
- Omit trailing periods in KDoc descriptions, including tag descriptions.
- Document every enum entry.
- Document each data class property using an `@property` tag.
- Document each function parameter using an `@param` tag.
- Include an `@return` tag only when the return type is not `Unit`.
- Keep tag descriptions concise and prefer short lines.

## Sudoku domain
- Preserve support for all supported board sizes.
- Avoid hardcoding assumptions specific to 9×9 boards.
- Keep Sudoku domain logic independent of Android and Compose APIs.