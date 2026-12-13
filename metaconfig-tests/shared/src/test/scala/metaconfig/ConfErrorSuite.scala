package metaconfig

import metaconfig.Conf.*

import ConfError.*
import TestImplicits.*

class ConfErrorSuite extends munit.FunSuite {

  def check(name: String, error: => ConfError, expected: => String)(implicit
      loc: munit.Location,
  ): Unit = test(name) {
    val obtained = error.toString.trim
    assertNoDiff(obtained, expected.trim)
  }

  check(
    "typeMismatch",
    typeMismatch("A", Str("B")),
    """Type mismatch;
      |  found    : String (value: "B")
      |  expected : A""".stripMargin,
  )

  check(
    "typeMismatch2",
    typeMismatch("A", "B", "C"),
    """Type mismatch at 'C';
      |  found    : B
      |  expected : A""".stripMargin,
  )

  check(
    "invalidFields",
    invalidFields(List("A"), List("B", "C")),
    "found option 'A' which wasn't expected, or isn't valid in this context.",
  )

  check(
    "missingField",
    missingField(Obj("foobar" -> Str("2"), "qux" -> Num(2)), "fuzbar"),
    """{"foobar": "2", "qux": 2} has no field 'fuzbar'. Did you mean 'foobar' instead?""",
  )

  check(
    "combine",
    message("message 1").combine(message("message 2")),
    """|2 errors
       |[E0] message 1
       |[E1] message 2""".stripMargin,
  )

  check(
    "deprecated",
    deprecated("name", "Use field instead", "v1.0"),
    """Setting 'name' is deprecated since version v1.0. Use field instead"""
      .stripMargin,
  )

  check(
    "fileDoesNotExist",
    fileDoesNotExist("/path/to.txt"),
    """File /path/to.txt does not exist.""".stripMargin,
  )

  check(
    "parseError", {
      val input = Input.VirtualFile(
        "foo.scala",
        """
          |object A {
          |  var x
          |}
        """.stripMargin,
      )
      val i = input.text.indexOf('v')
      val pos = Position.Range(input, i, i + 2)
      parseError(pos, "No var")
    },
    """|foo.scala:3:2 error: No var
       |  var x
       |  ^^^
       |""".stripMargin,
  )

  private val withNewline = Input.String(
    """|a = 1
       |preset = foobar
       |""".stripMargin.nl2lf,
  )

  private val withoutNewline = Input.String(
    """|a = 1
       |preset = foobar""".stripMargin.nl2lf,
  )

  private val withEmptyLine = Input.String(
    """|a = 1
       |
       |preset = foobar
       |""".stripMargin.nl2lf,
  )

  private def parseErrorAt(input: Input, offset: Int): String =
    parseError(Position.Range(input, offset, offset), "msg").msg

  test("parseError on the last line, without a trailing newline") {
    assertEquals(
      parseErrorAt(withoutNewline, 6),
      """|<input>:2:0 error: msg
         |preset = foobar
         |^
         |""".stripMargin.nl2lf,
    )
  }

  test("parseError on a line before the last") {
    assertEquals(
      parseErrorAt(withNewline, 0),
      """|<input>:1:0 error: msg
         |a = 1
         |^
         |""".stripMargin.nl2lf,
    )
  }

  test("parseError on the last line, with a trailing newline") {
    assertEquals(
      parseErrorAt(withNewline, 6),
      """|<input>:2:0 error: msg
         |preset = foobar
         |^
         |""".stripMargin.nl2lf,
    )
  }

  test("parseError at the end of the input, after a trailing newline") {
    assertEquals(
      parseErrorAt(withNewline, withNewline.text.length),
      """|<input>:3:0 error: msg
         |
         |^
         |""".stripMargin.nl2lf,
    )
  }

  test("parseError on an empty line") {
    def obtained = parseErrorAt(withEmptyLine, 6)
    assertEquals(
      obtained,
      """|<input>:2:0 error: msg
         |
         |^
         |""".stripMargin.nl2lf,
    )
  }

  test("parseError without a position") {
    def obtained = parseError(Position.None, "msg").msg
    assertEquals(
      obtained,
      """|<none>:0:-1 error: msg
         |""".stripMargin.nl2lf,
    )
  }
}
