package com.example.ime

data class KeySpec(
    val label: String,
    val output: String = label,
    val hint: String? = null,
    val weight: Float = 1f,
)

object KeyboardLayouts {
    val numberRow: List<KeySpec> = listOf(
        KeySpec("1"), KeySpec("2"), KeySpec("3"), KeySpec("4"), KeySpec("5"),
        KeySpec("6"), KeySpec("7"), KeySpec("8"), KeySpec("9"), KeySpec("0"),
    )

    val lettersRow1: List<KeySpec> = listOf(
        KeySpec("q", hint = "1"),
        KeySpec("w", hint = "2"),
        KeySpec("e", hint = "3"),
        KeySpec("r", hint = "4"),
        KeySpec("t", hint = "5"),
        KeySpec("y", hint = "6"),
        KeySpec("u", hint = "7"),
        KeySpec("i", hint = "8"),
        KeySpec("o", hint = "9"),
        KeySpec("p", hint = "0"),
    )

    val lettersRow2: List<KeySpec> = listOf(
        KeySpec("a"),
        KeySpec("s"),
        KeySpec("d"),
        KeySpec("f"),
        KeySpec("g"),
        KeySpec("h"),
        KeySpec("j"),
        KeySpec("k"),
        KeySpec("l"),
    )

    val lettersRow3: List<KeySpec> = listOf(
        KeySpec("z"),
        KeySpec("x"),
        KeySpec("c"),
        KeySpec("v"),
        KeySpec("b"),
        KeySpec("n"),
        KeySpec("m"),
    )

    val symbols1Row1: List<KeySpec> = listOf(
        KeySpec("1"), KeySpec("2"), KeySpec("3"), KeySpec("4"), KeySpec("5"),
        KeySpec("6"), KeySpec("7"), KeySpec("8"), KeySpec("9"), KeySpec("0"),
    )

    val symbols1Row2: List<KeySpec> = listOf(
        KeySpec("@"), KeySpec("#"), KeySpec("₫"), KeySpec("_"), KeySpec("&"),
        KeySpec("-"), KeySpec("+"), KeySpec("("), KeySpec(")"), KeySpec("/"),
    )

    val symbols1Row3: List<KeySpec> = listOf(
        KeySpec("*"), KeySpec("\""), KeySpec("'"), KeySpec(":"), KeySpec(";"),
        KeySpec("!"), KeySpec("?"),
    )

    val symbols2Row1: List<KeySpec> = listOf(
        KeySpec("~"), KeySpec("`"), KeySpec("|"), KeySpec("•"), KeySpec("√"),
        KeySpec("π"), KeySpec("÷"), KeySpec("×"), KeySpec("§"), KeySpec("Δ"),
    )

    val symbols2Row2: List<KeySpec> = listOf(
        KeySpec("£"), KeySpec("€"), KeySpec("$"), KeySpec("^"), KeySpec("°"),
        KeySpec("="), KeySpec("{"), KeySpec("}"), KeySpec("\\"), KeySpec("%"),
    )

    val symbols2Row3: List<KeySpec> = listOf(
        KeySpec("["), KeySpec("]"), KeySpec("<"), KeySpec(">"), KeySpec("©"),
        KeySpec("®"), KeySpec("…"),
    )
}
