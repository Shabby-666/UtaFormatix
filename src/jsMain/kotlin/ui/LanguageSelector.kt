package ui

import csstype.ClassName
import kotlinx.coroutines.launch
import mui.material.Menu
import mui.material.MenuItem
import org.w3c.dom.Element
import react.Props
import react.dom.aria.AriaRole
import react.dom.html.ReactHTML.div
import react.dom.html.ReactHTML.span
import react.useState
import ui.common.scopedFC
import ui.strings.Language
import ui.strings.changeLanguage
import mui.icons.material.Language as LanguageIcon

val LanguageSelector =
    scopedFC<LanguageSelectorProps> { props, scope ->
        var anchorElement: Element? by useState()
        var selectedLanguage by useState(Language.English)

        fun openMenu(currentTarget: Element) {
            anchorElement = currentTarget
        }

        fun closeMenu() {
            anchorElement = null
        }

        fun selectLanguage(language: Language) {
            scope.launch {
                changeLanguage(language.code)
                selectedLanguage = language
                props.onChangeLanguage(language)
            }
        }

        div {
            div {
                className = ClassName("uf-lang-btn")
                role = AriaRole.button
                tabIndex = 0
                onClick = { event -> openMenu(event.currentTarget) }
                LanguageIcon()
                span { +selectedLanguage.displayName }
            }

            Menu {
                anchorEl = anchorElement?.let { { _ -> it } }
                open = anchorElement != null
                onClose = { closeMenu() }
                Language.values().forEach { language ->
                    MenuItem {
                        selected = language == selectedLanguage
                        onClick = {
                            selectLanguage(language)
                            closeMenu()
                        }
                        +language.displayName
                    }
                }
            }
        }
    }

external interface LanguageSelectorProps : Props {
    var onChangeLanguage: (Language) -> Unit
}
