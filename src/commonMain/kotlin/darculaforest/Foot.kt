package darculaforest

fun Palette.generateFoot() = """
    [colors]
    background=${hexDigits(editorBg)}
    foreground=${hexDigits(fg)}
    selection-foreground=${hexDigits(fg)}
    selection-background=${hexDigits(selectionBg)}
    urls=${hexDigits(keyword)}

    regular0=${hexDigits(termBlack)}
    regular1=${hexDigits(termRed)}
    regular2=${hexDigits(termGreen)}
    regular3=${hexDigits(termYellow)}
    regular4=${hexDigits(termBlue)}
    regular5=${hexDigits(termMagenta)}
    regular6=${hexDigits(termCyan)}
    regular7=${hexDigits(termWhite)}

    bright0=${hexDigits(termBrightBlack)}
    bright1=${hexDigits(termBrightRed)}
    bright2=${hexDigits(termBrightGreen)}
    bright3=${hexDigits(termBrightYellow)}
    bright4=${hexDigits(termBrightBlue)}
    bright5=${hexDigits(termBrightMagenta)}
    bright6=${hexDigits(termBrightCyan)}
    bright7=${hexDigits(termBrightWhite)}
""".trimIndent()
