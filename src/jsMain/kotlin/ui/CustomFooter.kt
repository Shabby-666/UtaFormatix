package ui

import csstype.ClassName
import react.FC
import react.Props
import react.dom.html.AnchorTarget
import react.dom.html.ReactHTML.a
import react.dom.html.ReactHTML.div
import react.dom.html.ReactHTML.footer
import react.dom.html.ReactHTML.span
import ui.strings.Strings

val CustomFooter =
    FC<CustomFooterProps> { props ->
        footer {
            className = ClassName("uf-footer")
            div {
                a {
                    href = "https://github.com/Shabby-666/UtaFormatix?tab=License-1-ov-file#readme"
                    target = AnchorTarget._blank
                    +"UtaFormatixPlus © 2020 sdercolin"
                }
                separator()
                a {
                    href = "https://github.com/Shabby-666/UtaFormatix"
                    target = AnchorTarget._blank
                    +"GitHub"
                }
                separator()
                a {
                    href = "https://discord.gg/TyEcQ6P73y"
                    target = AnchorTarget._blank
                    +"Discord"
                }
                separator()
                a {
                    onClick = { props.onOpenEmbeddedPage(Strings.ReleaseNotesUrl) }
                    +"Release Notes"
                }
                separator()
                a {
                    onClick = { props.onOpenEmbeddedPage(Strings.GoogleAnalyticsUsageInfoUrl) }
                    +"About Usage of Google Analytics"
                }
            }
        }
    }

private fun react.ChildrenBuilder.separator() =
    span {
        className = ClassName("uf-footer-sep")
        +"|"
    }

external interface CustomFooterProps : Props {
    var onOpenEmbeddedPage: (urlKey: Strings) -> Unit
}
