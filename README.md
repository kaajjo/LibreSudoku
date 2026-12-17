
<div align="center">

# Libre-Sudoku
<div>
  <img src="https://m3-markdown-badges.vercel.app/stars/4/2/kaajjo/libresudoku">
  <img src="https://m3-markdown-badges.vercel.app/issues/4/2/kaajjo/libresudoku">
</div>
<div>
  <img src="https://ziadoua.github.io/m3-Markdown-Badges/badges/Android/android1.svg">
  <img src="https://ziadoua.github.io/m3-Markdown-Badges/badges/Kotlin/kotlin1.svg">
  <img src="https://ziadoua.github.io/m3-Markdown-Badges/badges/Weblate/weblate1.svg">
  <img src="https://ziadoua.github.io/m3-Markdown-Badges/badges/LicenceGPLv3/licencegplv31.svg">
</div>


<div>
  <a href="https://f-droid.org/en/packages/com.kaajjo.libresudoku/">
    <img src="https://f-droid.org/badge/get-it-on.png" height="100">
  </a>
  <a href="https://www.openapk.net/libresudoku/com.kaajjo.libresudoku/">
    <img src="https://www.openapk.net/images/openapk-badge.png" height=100>
  </a>
  <a href="https://www.androidfreeware.net/download-libresudoku-apk.html">
    <img src="https://www.androidfreeware.net/images/androidfreeware-badge.png" height=100>
  </a>
  <a href="https://www.rustore.ru/catalog/app/com.kaajjo.libresudoku">
    <img src="https://www.rustore.ru/help/icons/logo-color-dark.svg" height=90>
</div>

[![F-Droid](https://img.shields.io/f-droid/v/com.kaajjo.libresudoku?color=green&label=F-Droid&logo=f-droid)](https://f-droid.org/en/packages/com.kaajjo.libresudoku)
[![GitHub Latest Release](https://img.shields.io/github/v/release/kaajjo/libre-sudoku?label=Release&logo=GitHub)](https://github.com/kaajjo/Libre-Sudoku/releases/latest)
![GitHub Downloads (all assets, all releases)](https://img.shields.io/github/downloads/kaajjo/libresudoku/total?style=flat&logo=GitHub&logoColor=FFFFFF&label=Downloads&link=https%3A%2F%2Fgithub.com%2Fkaajjo%2FLibre-Sudoku%2Freleases)
[![Translation status](https://hosted.weblate.org/widgets/libresudoku/-/svg-badge.svg)](https://hosted.weblate.org/engage/libresudoku/)

</div>

![LibreSudoku Banner](https://github.com/kaajjo/Libre-Sudoku/assets/87094439/20b710de-4074-4e2e-8b94-04b55507874f")
Open Source sudoku application designed to be as user friendly and customizable as possible \
Built with [Jetpack Compose](https://developer.android.com/jetpack/compose) and [Material3](https://m3.material.io/)


## 📱 Screenshots 
<div>
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/1.jpg" width="25%" />
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/2.jpg" width="25%" />
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/3.jpg" width="25%" />
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/4.jpg" width="25%" />
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/5.jpg" width="25%" />
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/6.jpg" width="25%" />
</div>

## 💡 Features
- 6x6, 9x9, and 12x12 sudoku boards with 4 difficulty levels
- Countless customization options
- Advanced statistics and game history - previous games list, best and average times for each mode, win streak and percentage
- Saves. You can continue any unfinished game and start a new one whenever you want
- Tutorials for playing techniques
- Step-by-step hints that highlight where to look, explain the technique and let you apply or undo the move
- Create your own sudoku puzzles!
- Import custom sudoku files

## Updates
Install updates through your app store or download a new release from GitHub.
The app does not check for updates, download APKs, or request internet access.

## Future plans
- Complete set of sudoku technique tutorials
- Custom sudoku from gallery or camera picture
- More customization options (customize anything that can be customized🔥)

## Puzzle generation and solving

The classic Sudoku generator builds a complete grid using a randomized version of Knuth's Algorithm X. The solver stores candidate placements as bitmasks, one per exact cover constraint, and branches on the constraint with the fewest remaining candidates. The generator then removes clues one at a time. Since the previous puzzle had a unique solution, any alternative solution must differ in the newly emptied cell. The generator restores the clue if it finds such a solution.

A separate logical solver rates each puzzle using progressively larger sets of techniques, from singles to alternating inference chains and ALS-XZ. When the solver stalls, it keeps its deductions and enables the next set. For all board sizes, it records the hardest technique used and sums the weights of the individual steps. On 6x6 and 12x12 boards, the hardest technique determines the difficulty. On 9x9 boards, the total score can raise the difficulty above that level.

Smart hints use the same techniques on the current board. The solver rebuilds candidates from the filled cells. If your notes already reflect an elimination, it verifies the logic and continues to the next step. You can check the candidates in a selected cell, review earlier deductions or follow a chain one link at a time.

In Killer Sudoku, hints check which sets of distinct digits can fill the empty cells of a cage. They can place a forced number or rule out candidates that leave no way to reach the total. Checking a selected cell shows an example sum for each remaining candidate. If an entry repeats a number in the cage or makes the sum impossible, the hint explains why.

At the “All techniques” level, hints can also test a candidate on a copy of the board and follow forced singles. If a cell runs out of candidates or a digit has nowhere to go, the hint shows the contradiction and offers to remove the original candidate. These forcing chains require all three singles techniques to be enabled. They do not affect difficulty ratings.

## 🌍 Translation
You can help to translate LibreSudoku into your language at [Hosted Weblate](https://hosted.weblate.org/engage/libresudoku/)\
[![Translation status](https://hosted.weblate.org/widgets/libresudoku/-/multi-auto.svg)](https://hosted.weblate.org/engage/libresudoku/)

## Credits

† [Tachiyomi](https://github.com/tachiyomiorg/tachiyomi)

[Seal](https://github.com/JunkFood02/Seal)

[Open Sudoku](https://gitlab.com/opensudoku/opensudoku)

[Privacy Friendly Sudoku](https://github.com/SecUSo/privacy-friendly-sudoku)

## License
[![](https://img.shields.io/github/license/kaajjo/libre-sudoku)](https://github.com/kaajjo/libre-sudoku/blob/main/LICENSE)
