package ui.strings

import com.sdercolin.utaformatix.data.UtaFormatixDataVersion
import core.io.MusicXml.MUSIC_XML_VERSION
import ui.strings.Language.English
import ui.strings.Language.French
import ui.strings.Language.Japanese
import ui.strings.Language.Russian
import ui.strings.Language.SimplifiedChinese

enum class Strings(
    val en: String,
    val ja: String,
    val zhCN: String,
    val ru: String = en,
    val fr: String = en,
) {
    LanguageDisplayName(
        en = English.displayName,
        ja = Japanese.displayName,
        zhCN = SimplifiedChinese.displayName,
        ru = Russian.displayName,
        fr = French.displayName,
    ),
    ReportFeedbackTooltip(
        en = "Send feedback",
        ja = "フィードバックを送信",
        zhCN = "提交反馈",
        ru = "Отправить отзыв",
        fr = "Envoyer vos retours",
    ),
    FrequentlyAskedQuestionTooltip(
        en = "Frequently Asked Questions",
        ja = "よくある質問",
        zhCN = "常见问题解答",
        ru = "Часто задаваемые вопросы",
        fr = "Questions Fréquemment Posées",
    ),
    ImportProjectCaption(
        en = "Import Project",
        ja = "プロジェクトをインポート",
        zhCN = "导入工程",
        ru = "Импортирование проекта",
        fr = "Importation de projet",
    ),
    SelectOutputFormatCaption(
        en = "Select Output Format",
        ja = "出力形式を選ぶ",
        zhCN = "选择输出格式",
        ru = "Выбор выходного формата",
        fr = "Sélectionner le Format de Sortie",
    ),
    ConfigurationEditorCaption(
        en = "Configuration",
        ja = "設定",
        zhCN = "设置",
        ru = "Конфигурация",
        fr = "Configuration",
    ),
    ExportCaption(
        en = "Export",
        ja = "エクスポート",
        zhCN = "导出",
        ru = "Экспорт",
        fr = "Exportation",
    ),
    ExporterTitleSuccess(
        en = "Process finished successfully.",
        ja = "処理に成功しました。",
        zhCN = "处理已完成。",
        ru = "Процесс успешно завершен",
        fr = "Processus terminé avec succès.",
    ),
    LyricsTypeUnknown(
        en = "Unknown",
        ja = "不明",
        zhCN = "未知",
        ru = "Неизвестно",
        fr = "Inconnu",
    ),
    LyricsTypeRomajiCV(
        en = "Romaji CV",
        ja = "単独音（ローマ字）",
        zhCN = "罗马字单独音",
        ru = "Ромадзи CV",
        fr = "Romaji CV",
    ),
    LyricsTypeRomajiVCV(
        en = "Romaji VCV",
        ja = "連続音（ローマ字）",
        zhCN = "罗马字连续音",
        ru = "Ромадзи VCV",
        fr = "Romaji VCV",
    ),
    LyricsTypeKanaCV(
        en = "Kana CV",
        ja = "単独音（ひらがな）",
        zhCN = "假名单独音",
        ru = "Кана CV",
        fr = "Kana CV",
    ),
    LyricsTypeKanaVCV(
        en = "Kana VCV",
        ja = "連続音（ひらがな）",
        zhCN = "假名连续音",
        ru = "Кана VCV",
        fr = "Kana VCV",
    ),
    JapaneseLyricsConversion(
        en = "Cleanup and convert lyrics (only for Japanese lyrics)",
        ja = "歌詞のSuffix除去・変換（日本語歌詞のみ対応）",
        zhCN = "清理并转换歌词（仅日语）",
        ru = "Очистка и преобразование текстов (только для японских текстов)",
        fr = "Nettoyage et conversion des paroles (seulement pour les paroles en japonais)",
    ),
    FromLyricsTypeLabel(
        en = "Original lyrics type (analysis result: {{type}})",
        ja = "変換元の歌詞タイプを選択（分析結果：{{type}}）",
        zhCN = "原歌词类型（分析结果为：{{type}}）",
        ru = "Исходный тип текстов (результат анализа: {{type}})",
        fr = "Type de paroles originales (résultat de l'analyse : {{type}})",
    ),
    ToLyricsTypeLabel(
        en = "Target lyrics type",
        ja = "変換先の歌詞タイプを選択",
        zhCN = "目标歌词类型",
        ru = "Целевой тип текстов",
        fr = "Type de paroles cible",
    ),
    ChinesePinyinConversion(
        en = "Convert lyrics in Chinese characters to Pinyin",
        ja = "中国語歌詞（漢字）を Pinyin に変換",
        zhCN = "将中文汉字歌词转换为拼音",
        ru = "Преобразовать тексты на китайском языке в пиньинь",
        fr = "Convertir les paroles en caractères chinois en pinyin",
    ),
    LyricsReplacement(
        en = "Replace lyrics",
        ja = "歌詞を置き換える",
        zhCN = "替换歌词",
        ru = "Заменить тексты",
        fr = "Remplacer les paroles",
    ),
    LyricsReplacementDescription(
        en =
            "Replace lyrics that pass the filter.\n- Presets are loaded according to original format and " +
                "target format.\n- If you use \"{{regex}}\" as the \"{{matchType}}\", " +
                "you can use placeholders like \"\$1\", \"$2\", etc. in \"{{to}}\" to fill in the captured groups.",
        ja =
            "フィルターに合致する歌詞を置き換える。\n・一部のフォーマットではプリセットが自動的に適用されます。\n" +
                "・「{{matchType}}」で「{{regex}}」使用する場合、「{{to}}」に「$1」、「$2」などのプレースホルダーを用いて、" +
                "キャプチャされたグループを入れることができます。",
        zhCN =
            "替换可通过过滤器的歌词。\n- 转换部分格式时，预设将会被加载。\n- 在使用“{{regex}}”类型的“{{matchType}}”时，" +
                "您可以在“{{to}}”中使用“$1”、“$2”等占位符来填充被捕获的分组。",
        ru =
            "Замените тексты, которые проходят фильтр.\n- Пресеты загружаются в соответсвии с " +
                "исходным и целевым форматом.\n- Если вы используете \"{{regex}}\" в качестве " +
                "\"{{matchType}}\", вы можете использовать заполнители типа \"\$1\", \"$2\", и т.д. " +
                "в \"{{to}}\" для заполнения захваченных групп.",
        fr =
            "Remplacez les paroles qui passent le filtre.\n- Les préréglages sont chargés en fonction " +
                "du format d'origine et du format cible. Si vous utilisez \"{{regex}}\" comme \"{{matchType}}\", " +
                "vous pouvez utiliser des caractères de remplacement comme \"\$1\", \"$2\", etc. dans \"{{to}}\" " +
                "pour remplir les groupes capturés.",
    ),
    LyricsReplacementItemLabel(
        en = "#{{number}}",
        ja = "#{{number}}",
        zhCN = "#{{number}}",
        ru = "#{{number}}",
        fr = "#{{number}}",
    ),
    LyricsReplacementAddItemButton(
        en = "Add replacement rule",
        ja = "置換ルールを追加",
        zhCN = "添加替换规则",
        ru = "Добавить правило замены",
        fr = "Ajouter une règle de remplacement",
    ),
    LyricsReplacementFilterTypeLabel(
        en = "Filter type",
        ja = "フィルタータイプ",
        zhCN = "过滤器类型",
        ru = "Тип фильтра",
        fr = "Type de filtre",
    ),
    LyricsReplacementFilterTypeNone(
        en = "None",
        ja = "なし",
        zhCN = "无",
        ru = "Нет",
        fr = "Aucun",
    ),
    LyricsReplacementFilterTypeExact(
        en = "Exact",
        ja = "完全一致",
        zhCN = "完全匹配",
        ru = "Точный",
        fr = "Exact",
    ),
    LyricsReplacementFilterTypeContaining(
        en = "Containing",
        ja = "含む",
        zhCN = "包含",
        ru = "Содержащий",
        fr = "Contenant",
    ),
    LyricsReplacementFilterTypePrefix(
        en = "Prefix",
        ja = "前方一致",
        zhCN = "前缀",
        ru = "Префикс",
        fr = "Préfixe",
    ),
    LyricsReplacementFilterTypeSuffix(
        en = "Suffix",
        ja = "後方一致",
        zhCN = "后缀",
        ru = "Суффикс",
        fr = "Suffixe",
    ),
    LyricsReplacementFilterTypeRegex(
        en = "Regex",
        ja = "正規表現",
        zhCN = "正则表达式",
        ru = "Регулярное выражение",
        fr = "Regex",
    ),
    LyricsReplacementFilterTextLabel(
        en = "Filter",
        ja = "フィルター",
        zhCN = "过滤器",
        ru = "Фильтр",
        fr = "Filtre",
    ),
    LyricsReplacementMatchTypeLabel(
        en = "Match type",
        ja = "マッチタイプ",
        zhCN = "匹配类型",
        ru = "Тип совпадения",
        fr = "Type de match",
    ),
    LyricsReplacementMatchTypeAll(
        en = "All",
        ja = "全部",
        zhCN = "全部",
        ru = "Все",
        fr = "Tout",
    ),
    LyricsReplacementMatchTypeExact(
        en = "Exact",
        ja = "完全一致",
        zhCN = "完全匹配",
        ru = "Точный",
        fr = "Exact",
    ),
    LyricsReplacementMatchTypeRegex(
        en = "Regex",
        ja = "正規表現",
        zhCN = "正则表达式",
        ru = "Регулярное выражение",
        fr = "Regex",
    ),
    LyricsReplacementFromTextLabel(
        en = "From",
        ja = "置換元",
        zhCN = "替换源",
        ru = "Из",
        fr = "De",
    ),
    LyricsReplacementToTextLabel(
        en = "To",
        ja = "置換先",
        zhCN = "替换为",
        ru = "До",
        fr = "À",
    ),
    LyricsMapping(
        en = "Map lyrics to lyrics or phonemes",
        ja = "歌詞を歌詞または発音記号にマッピング",
        zhCN = "将歌词映射到歌词或音素",
        ru = "Сопоставление текстов с текстами или фонемами",
        fr = "Mapper les paroles sur les paroles ou les phonèmes",
    ),
    LyricsMappingDescription(
        en = "Only lyrics that exactly match the key will be mapped.",
        ja = "キーと完全一致する歌詞のみマッピングされます。",
        zhCN = "只有与键完全相同的歌词才会被映射。",
        ru = "Будут сопоставлены только те тексты, которые полностью совпадают с ключом.",
        fr = "Seules les paroles correspondant exactement à la clé seront mappées.",
    ),
    LyricsMappingPreset(
        en = "Preset",
        ja = "プリセット",
        zhCN = "预设",
        ru = "Пресет",
        fr = "Préréglage",
    ),
    LyricsMappingPresetClear(
        en = "Clear",
        ja = "クリア",
        zhCN = "清空",
        ru = "Очистить",
        fr = "Effacer",
    ),
    LyricsMappingToPhonemes(
        en = "Write as phonemes instead",
        ja = "発音記号として書き出す",
        zhCN = "改为写入音素",
        ru = "Записать как фонемы",
        fr = "Écrire en tant que phonèmes à la place",
    ),
    LyricsMappingMapPlaceholder(
        en = "Write a mapping entry per line in the format of \"{from}={to}\".",
        ja = "「{from}={to}」の形式で、一行に一つのマッピングエントリーを書き込んでください。",
        zhCN = "请按照“{from}={to}”的格式，每行写入一个映射条目。",
        ru = "Запишите запись отображения на строку в формате \"{from}={to}\".",
        fr = "Écrivez une entrée de mappage par ligne au format \"{from}={to}\".",
    ),
    PhonemesConversion(
        en = "Convert phonemes",
        ja = "発音記号を変換",
        zhCN = "转换音素",
        ru = "Конвертировать фонемы",
        fr = "Convertir les phonèmes",
    ),
    PhonemesConversionEnableMapping(
        en = "Map phonemes",
        ja = "発音記号をマッピング",
        zhCN = "映射音素",
        ru = "Сопоставить фонемы",
        fr = "Mapper les phonèmes",
    ),
    PhonemesConversionEnableMappingDescription(
        en = "Enable phonemes mapping with a customizable mapping table. If disabled, phonemes are copied as is.",
        ja = "カスタマイズ可能なマッピングテーブルを使用して発音記号をマッピングします。無効にすると、発音記号はそのままコピーされます。",
        zhCN = "使用可自定义的映射表映射音素。如果禁用，音素将被直接复制。",
        ru =
            "Включить отображение фонем с помощью настраиваемой таблицы отображения. " +
                "Если отключено, фонемы копируются как есть.",
        fr =
            "Activer le mappage des phonèmes avec une table de mappage personnalisable. " +
                "Si désactivé, les phonèmes sont copiés tels quels.",
    ),
    PhonemesMappingPreset(
        en = "Preset",
        ja = "プリセット",
        zhCN = "预设",
        ru = "Пресет",
        fr = "Préréglage",
    ),
    PhonemesMappingPresetNoOption(
        en = "No available preset",
        ja = "使えるプリセットがありません",
        zhCN = "没有可用的预设",
        ru = "Нет доступных пресетов",
        fr = "Aucun préréglage disponible",
    ),
    PhonemesMappingPresetClear(
        en = "Clear",
        ja = "クリア",
        zhCN = "清空",
        ru = "Очистить",
        fr = "Effacer",
    ),
    PhonemesMappingMapPlaceholder(
        en =
            "Write a mapping entry per line in the format of \"{from}={to}\". " +
                "Whitespace \" \" can be used to combine multiple phonemes as a set.",
        ja =
            "「{from}={to}」の形式で、一行に一つのマッピングエントリーを書き込んでください。" +
                "複数の発音記号をセットとして扱う場合は、空白「 」を使用してください。",
        zhCN = "请按照“{from}={to}”的格式，每行写入一个映射条目。空格“ ”可以用于将多个音素组合成一个集合。",
        ru =
            "Запишите запись отображения на строку в формате \"{from}={to}\". " +
                "Пробел \" \" можно использовать для объединения нескольких фонем в качестве набора.",
        fr =
            "Écrivez une entrée de mappage par ligne au format \"{from}={to}\". " +
                "L'espace blanc \" \" peut être utilisé pour combiner plusieurs phonèmes en un ensemble.",
    ),
    ConvertPitchData(
        en = "Convert pitch parameters",
        ja = "ピッチパラメータを変換",
        zhCN = "转换音高参数",
        ru = "Конвертировать параметры питча",
        fr = "Convertir les paramètres de hauteur",
    ),
    ConvertPitchDataDescription(
        en = "It may take some time to process with this option.",
        ja = "処理に時間がかかることがあります。",
        zhCN = "该选项可能会增加处理时间。",
        ru = "Обработка с помощью этого параметра может занять некоторое время.",
        fr = "Le traitement peut prendre un certain temps avec cette option.",
    ),
    ProjectZoom(
        en = "Zoom in/out project",
        ja = "プロジェクトをズームイン・ズームアウト",
        zhCN = "缩放工程",
        ru = "Приблизить/отдалить проект",
        fr = "Zoom avant/arrière du projet",
    ),
    ProjectZoomDescription(
        en =
            "Change Bpm and notes in parallel so that the actual singing speed is kept. For example," +
                "with factor 2, 60 bpm becomes 120 bpm and all notes become twice the length",
        ja =
            "実際の速度を変更しないようBPMやノートなどを同時に変更します。例えば、60 bpmの曲に因子2をかけると、" +
                "120 bpmになり、すべてのノートの長さも2倍になります。",
        zhCN =
            "在不改变实际演唱速度的前提下，同时调整 BPM 和音符长度。例如，将 60 BPM 的工程按系数 2 缩放后，" +
                "BPM 变为 120，所有音符长度也会翻倍。",
        ru =
            "Изменяйте BPM и длину нот одновременно, чтобы фактическая скорость исполнения не изменилась." +
                " Например, при коэффициенте 2 значение 60 BPM станет 120 BPM," +
                " а все ноты станут вдвое длиннее.",
        fr =
            "Modifiez le BPM et la longueur des notes en parallèle afin de conserver la vitesse réelle d'exécution." +
                " Par exemple, avec un facteur 2, 60 BPM devient 120 BPM," +
                " et toutes les notes deviennent deux fois plus longues.",
    ),
    ProjectZoomWarning(
        en = "Current settings may be destructive because some time signatures have to be moved to measure heads.",
        ja = "この設定ではプロジェクトを適切に変換できないことがあります。一部の拍子記号を小節の始まりに移動させることになります。",
        zhCN = "该设置可能导致转换结果不准确，因为部分拍号将被移动到小节开头。",
        ru =
            "Текущие настройки могут привести к потере данных," +
                " так как некоторые тактовые размеры придётся сдвинуть к началу такта.",
        fr =
            "Les paramètres actuels peuvent être destructeurs," +
                " car certaines signatures rythmiques devront être déplacées au début de la mesure.",
    ),
    ProjectZoomLabel(
        en = "Factor",
        ja = "因子",
        zhCN = "系数",
        ru = "Коэффицент",
        fr = "Coefficient",
    ),
    ProjectSplit(
        en = "Split project",
        ja = "プロジェクトを分割",
        zhCN = "分割工程",
        ru = "Разделить проект",
        fr = "Diviser le projet",
    ),
    ProjectSplitDescription(
        en = "If the project has more tracks than the specified number, it will be split into multiple projects.",
        ja = "プロジェクトのトラック数が指定した数より多い場合、複数のプロジェクトに分割されます。",
        zhCN = "如果工程的轨道数超过指定的数量，它将被分割成多个工程。",
        ru = "Если в проекте больше дорожек, чем указанное количество, он будет разделен на несколько проектов.",
        fr = "Si le projet a plus de pistes que le nombre spécifié, il sera divisé en plusieurs projets.",
    ),
    ProjectSplitMaxTrackCountLabel(
        en = "Max track count",
        ja = "最大トラック数",
        zhCN = "最大轨道数",
        ru = "Максимальное количество дорожек",
        fr = "Nombre maximal de pistes",
    ),
    NextButton(
        en = "Next",
        ja = "次へ",
        zhCN = "下一步",
        ru = "Далее",
        fr = "Suivant",
    ),
    ConfirmButton(
        en = "OK",
        ja = "OK",
        zhCN = "确定",
        ru = "ОК",
        fr = "OK",
    ),
    CancelButton(
        en = "Cancel",
        ja = "キャンセル",
        zhCN = "取消",
        ru = "Назад",
        fr = "Annuler",
    ),
    ReportButton(
        en = "Report",
        ja = "問題を報告",
        zhCN = "提交报告",
        ru = "Сообщить",
        fr = "Signaler",
    ),
    DoNotShownAgainButton(
        en = "Don't show again",
        ja = "次回から表示しない",
        zhCN = "不再显示",
        ru = "Больше не показывать",
        fr = "Ne plus afficher",
    ),
    ImportFileDescription(
        en = "Drop files or Click to import",
        ja = "ファイルをドロップするか、クリックしてインポート",
        zhCN = "拖放文件或点击导入",
        ru = "Перетащите файлы или нажмите, чтобы импортировать",
        fr = "Déposer les fichiers ou Cliquer ici pour importer",
    ),
    ImportFileSubDescription(
        en =
            "Supported file types: VSQX, VPR, VPRX, VSQ, MID, USTs," +
                " USTX, CCS, MUSICXML, XML, SVP, S5P, DV, PPSF(NT), TSSLN, UFDATA",
        ja =
            "サポートされているファイル形式：VSQX、VPR、VPRX、VSQ、MID、UST（複数可）、" +
                "USTX、CCS、MUSICXML、XML、SVP、S5P、DV、PPSF（NT）、TSSLN、UFDATA",
        zhCN =
            "支持的文件类型：VSQX、VPR、VPRX、VSQ、MID、UST（允许复数个）、" +
                "USTX、CCS、MUSICXML、XML、SVP、S5P、DV、PPSF（NT）、TSSLN、UFDATA",
        ru =
            "Поддерживаемые форматы файлов: VSQx, VPR, VPRX, VSQ, MID, UST," +
                " USTX, CCS, MusicXML, XML, SVP, S5P, DV, PPSF(NT), TSSLN, UFDATA",
        fr =
            "Types de fichiers pris en charge : VSQX, VPR, VPRX, VSQ, MID, USTs," +
                " USTX, CCS, MUSICXML, XML, SVP, S5P, DV, PPSF(NT), TSSLN, UFDATA",
    ),
    UnsupportedFileTypeImportError(
        en = "Unsupported file type",
        ja = "サポートされていないファイル形式です",
        zhCN = "不支持的文件类型",
        ru = "Неподдерживаемый формат файла",
        fr = "Type de fichier non supporté",
    ),
    UnsupportedLegacyPpsfError(
        en = "Legacy ppsf file format is not supported (only ppsf for Piapro Studio NT is supported)",
        ja = "レガシー ppsf ファイル形式はサポートされていません（Piapro Studio NTのみサポートされています）",
        zhCN = "不支持旧版ppsf文件格式（仅支持 ppsf for Piapro Studio NT）",
        ru = "Устаревший формат файла ppsf не поддерживается. (Поддерживается только ppsf от Piapro Studio NT)",
        fr =
            "Le format de fichier ppsf hérité n'est pas pris en charge (seul ppsf pour Piapro Studio NT " +
                "est pris en charge)",
    ),
    MultipleFileImportError(
        en = "Multiple files of {{format}} could not be imported in one go",
        ja = "複数の{{format}}ファイルを一度にインポートすることはできません",
        zhCN = "无法同时导入多个{{format}}文件",
        ru = "Несколько файлов {{format}} не удалось импортировать за один раз",
        fr = "Plusieurs fichiers de {{format}} n'ont pas pu être importés en une seule fois",
    ),
    ImportErrorDialogTitle(
        en = "Failed to import the project",
        ja = "プロジェクトのインポートに失敗しました",
        zhCN = "无法导入该工程",
        ru = "Не удалось импортировать проект",
        fr = "Échec de l'importation du projet",
    ),
    ProcessErrorDialogTitle(
        en = "An error happened during the process",
        ja = "処理中に下記のエラーが発生しました",
        zhCN = "在处理中发生了以下错误",
        ru = "Во время процесса произошла ошибка",
        fr = "Une erreur s'est produite pendant le processus",
    ),
    ErrorDialogDescription(
        en =
            "If you find any problems, please help us collect error information" +
                " for better performance of this application by submitting a feedback report.",
        ja = "サービス向上のためにエラー情報を収集しております。問題を発見した場合、フィードバックにご協力をお願いします。",
        zhCN = "如您在使用中发现问题，您可以向我们提交反馈表单。感谢您对本应用的改善所提供的帮助！",
        ru =
            "Если вы обнаружите какие-либо проблемы, пожалуйста, помогите нам собрать информацию об ошибках" +
                "  для повышения производительности этого приложения, отправив отчет об обратной связи.",
        fr =
            "Si vous rencontrez des problèmes, aidez-nous à collecter des informations sur les erreurs" +
                " pour une meilleure performance de cette application en soumettant" +
                " un rapport de vos retours. (SEULEMENT EN ANGLAIS)",
    ),
    ReportUrl(
        en = "https://forms.gle/3Es3ZomcYKNHWBvp6",
        ja = "https://forms.gle/kDY9chZBjGATXqpE8",
        zhCN = "https://forms.gle/nJVdrsfwMhbNXEYUA",
        ru = "https://forms.gle/vTNUE78QzURB7YcBA",
        fr = "https://forms.gle/3Es3ZomcYKNHWBvp6",
    ),
    FaqUrl(
        en = "https://gist.githubusercontent.com/sdercolin/4d835e7e201a39504f5321f67d254209/raw",
        ja = "https://gist.githubusercontent.com/sdercolin/f1de7c1f7a894f1fc8f77b17f3e8f77d/raw",
        zhCN = "https://gist.githubusercontent.com/sdercolin/1a940a1357e2a6a5c10561482536bdba/raw",
        ru = "https://gist.githubusercontent.com/KagamineP/d5837aa5f1b3be3b05aed5cd63b2afe2/raw",
        fr = "https://gist.githubusercontent.com/Exorcism0666/29e1c09eb471bccc270cc0a02992a0b1/raw",
    ),
    ReleaseNotesUrl(
        en = "release-notes.md",
        ja = "release-notes.md",
        zhCN = "release-notes.md",
        ru = "release-notes.md",
        fr = "release-notes.md",
    ),
    GoogleAnalyticsUsageInfoUrl(
        en = "https://gist.githubusercontent.com/sdercolin/b5d4cf81434ea381d8836e0015681029/raw",
        ja = "https://gist.githubusercontent.com/sdercolin/b5d4cf81434ea381d8836e0015681029/raw",
        zhCN = "https://gist.githubusercontent.com/sdercolin/b5d4cf81434ea381d8836e0015681029/raw",
        ru = "https://gist.githubusercontent.com/KagamineP/71234d007f2674b2f8fd8b74d2ebb8fc/raw",
    ),
    ImportWarningTitle(
        en = "The following exceptions happened during the import process.",
        ja = "インポート中に下記の例外が発生しました。",
        zhCN = "导入过程中出现了下列异常。",
        ru = "В процессе импорта произошли следующие исключения.",
        fr = "Les exceptions suivantes se sont produites pendant le processus d'importation.",
    ),
    ImportWarningTempoNotFound(
        en = "- No tempo labels found in the imported project.",
        ja = "- テンポ記号が見つかりませんでした。",
        zhCN = "- 在导入的工程中未找到速度记号。",
        ru = "- Метки темпа не найдены в импортированном проекте.",
        fr = "- Aucun tempo n'a été trouvé dans le projet importé.",
    ),
    ImportWarningTempoIgnoredInFile(
        en = "- Tempo label ({{bpm}}) at tick {{tick}} in file [{{file}}] was ignored.",
        ja = "- ファイル[{{file}}]の tick {{tick}} にあるテンポ記号（{{bpm}}）を読み込めませんでした。",
        zhCN = "- 未能读取文件[{{file}}]中 tick {{tick}} 处的速度记号（{{bpm}}）。",
        ru = "- Метка темпа ({{bpm}}) на отметке {{tick}} в файле [{{file}}] была проигнорирована.",
        fr = "- Le tempo ({{bpm}}) au tick {{tick}} du fichier [{{file}}] a été ignorée.",
    ),
    ImportWarningTempoIgnoredInTrack(
        en = "- Tempo label ({{bpm}}) at tick {{tick}} in Track {{number}}: [{{name}}] was ignored.",
        ja = "- トラック{{number}}：[{{name}}]のtick {{tick}}にあるテンポ記号（{{bpm}}）を読み込めませんでした。",
        zhCN = "- 未能读取音轨{{number}}：[{{name}}]中tick {{tick}}处的速度记号（{{bpm}}）。",
        ru = "- Метка темпа ({{bpm}}) на отметке {{tick}} в треке {{number}}: [{{name}}] была проигнорирована.",
        fr = "- Le tempo ({{bpm}}) au tick {{tick}} de la piste {{number}}: [{{name}}] a été ignoré.",
    ),
    ImportWarningTempoIgnoredInPreMeasure(
        en = "- Tempo label ({{bpm}}) in pre-measures was ignored.",
        ja = "- プリメジャーにあるテンポ記号（{{bpm}}）を読み込めませんでした。",
        zhCN = "- 未能读取前置小节中的速度记号（{{bpm}}）。",
        ru = "- Метка темпа ({{bpm}}) в предварительных тактах была проигнорирована.",
        fr = "- Le tempo ({{bpm}}) dans les pré-mesures a été ignoré.",
    ),
    ImportWarningDefaultTempoFixed(
        en = "- Default tempo was too large ({{bpm}}), so it was fixed to 120.",
        ja = "- デフォルトテンポが大きすぎる（{{bpm}}）ので、120に修正しました。",
        zhCN = "- 默认速度过大（{{bpm}}），已修正为120。",
        ru = "- Темп по умолчанию слишком большой ({{bpm}}), поэтому он был исправлен на 120.",
        fr = "- Le tempo par défaut était trop grand ({{bpm}}), il a donc été fixé à 120.",
    ),
    ImportWarningTimeSignatureNotFound(
        en = "- No time signature labels found in the imported project.",
        ja = "- 拍子記号が見つかりませんでした。",
        zhCN = "- 在导入的工程中未找到节拍记号。",
        ru = "- В импортированном проекте не найдено меток временных сигнатур.",
        fr = "- Aucune signature rythmique n'a trouvé dans le projet importé.",
    ),
    ImportWarningTimeSignatureIgnoredInTrack(
        en =
            "- Time signature label ({{timeSignature}}) at measure {{measure}}" +
                " in Track {{number}}: [{{name}}] was ignored.",
        ja = "- トラック{{number}}：[{{name}}]の小節{{measure}}にある拍子記号（{{timeSignature}}）を読み込めませんでした。",
        zhCN = "- 未能读取音轨{{number}}：[{{name}}]中小节{{measure}}处的节拍记号（{{timeSignature}}）。",
        ru =
            "- Метка тактового размера ({{timeSignature}}) в такте {{measure}}" +
                " в треке {{number}}: [{{name}}] была проигнорирована.",
        fr =
            "- La signature rythmique ({{timeSignature}}) à la mesure {{measure}}" +
                " de la piste {{number}} : [{{name}}] a été ignorée.",
    ),
    ImportWarningTimeSignatureIgnoredInPreMeasure(
        en = "- Time signature label ({{timeSignature}}) in pre-measures was ignored.",
        ja = "- プリメジャーにある拍子記号（{{timeSignature}}）を読み込めませんでした。",
        zhCN = "- 未能读取前置小节中的节拍记号（{{timeSignature}}）。",
        ru = "- Метка тактового размера ({{timeSignature}}) в предварительных тактах была проигнорирована.",
        fr = "- La signature rythmique ({{timeSignature}}) dans les pré-mesures a été ignorée.",
    ),
    ImportWarningIncompatibleFormatSerializationVersion(
        en =
            "- Some data may have been lost because the input file has an incompatible serialization version:" +
                " {{dataVersion}}. Current version is {{currentVersion}}.",
        ja =
            "- 入力ファイルのシリアライゼーションバージョン {{dataVersion}} への互換性がないため、すべてのデータを読み込んでいない" +
                "可能性があります。現在のバージョンは {{currentVersion}} です。",
        zhCN = "- 由于导入文件的序列化版本（{{dataVersion}}）与当前版本不兼容，部分数据可能已丢失。当前版本：{{currentVersion}}。",
        ru =
            "- Некоторые данные могли быть потеряны, так как версия сериализации входного файла несовместима:" +
                " {{dataVersion}}. Текущая версия: {{currentVersion}}.",
        fr =
            "- Certaines données ont pu être perdues car le fichier importé" +
                " utilise une version de sérialisation incompatible :" +
                " {{dataVersion}}. La version actuelle est {{currentVersion}}.",
    ),
    VsqxFormatDescription(
        en = "Project for VOCALOID4",
        ja = "VOCALOID4 プロジェクト",
        zhCN = "VOCALOID4 工程",
        ru = "Проект для VOCALOID4",
        fr = "Projet pour VOCALOID4",
    ),
    VprFormatDescription(
        en = "Project for VOCALOID5",
        ja = "VOCALOID5 プロジェクト",
        zhCN = "VOCALOID5 工程",
        ru = "Проект для VOCALOID5",
        fr = "Projet pour VOCALOID5",
    ),
    VprxFormatDescription(
        en = "Project for VOCALOID7",
        ja = "VOCALOID7 プロジェクト",
        zhCN = "VOCALOID7 工程",
        ru = "Проект для VOCALOID7",
        fr = "Projet pour VOCALOID7",
    ),
    UstFormatDescription(
        en = "Project for UTAU",
        ja = "UTAU プロジェクト",
        zhCN = "UTAU 工程",
        ru = "Проект для UTAU",
        fr = "Projet pour UTAU",
    ),
    UstxFormatDescription(
        en = "Project for OpenUtau",
        ja = "OpenUtau プロジェクト",
        zhCN = "OpenUtau 工程",
        ru = "Проект для OpenUtau",
        fr = "Projet pour OpenUtau",
    ),
    CcsFormatDescription(
        en = "Project for CeVIO Creative Studio",
        ja = "CeVIO Creative Studio プロジェクト",
        zhCN = "CeVIO Creative Studio 工程",
        ru = "Проект для CeVIO Creative Studio",
        fr = "Projet pour CeVIO Creative Studio",
    ),
    SvpFormatDescription(
        en = "Project for Synthesizer V Studio",
        ja = "Synthesizer V Studio プロジェクト",
        zhCN = "Synthesizer V Studio 工程",
        ru = "Проект для Synthesizer V Studio",
        fr = "Projet pour Synthesizer V Studio",
    ),
    S5pFormatDescription(
        en = "Project for Synthesizer V",
        ja = "Synthesizer V プロジェクト",
        zhCN = "Synthesizer V 工程",
        ru = "Проект для Synthesizer V",
        fr = "Projet pour Synthesizer V",
    ),
    MusicXmlFormatDescription(
        en = "MusicXML $MUSIC_XML_VERSION (CeVIO style)",
        ja = "MusicXML $MUSIC_XML_VERSION （CeVIO基準に準じる）",
        zhCN = "MusicXML $MUSIC_XML_VERSION（参照CeVIO标准）",
        ru = "MusicXML $MUSIC_XML_VERSION (стиль CeVIO)",
        fr = "MusicXML $MUSIC_XML_VERSION (style CeVIO)",
    ),
    DvFormatDescription(
        en = "Project for DeepVocal",
        ja = "DeepVocal プロジェクト",
        zhCN = "DeepVocal 工程",
        ru = "Проект для DeepVocal",
        fr = "Projet pour DeepVocal",
    ),
    VsqFormatDescription(
        en = "Project for VOCALOID2",
        ja = "VOCALOID2 プロジェクト",
        zhCN = "VOCALOID2 工程",
        ru = "Проект для VOCALOID2",
        fr = "Projet pour VOCALOID2",
    ),
    VocaloidMidiFormatDescription(
        en = "Project for VOCALOID1",
        ja = "VOCALOID1 プロジェクト",
        zhCN = "VOCALOID1 工程",
        ru = "Проект для VOCALOID1",
        fr = "Projet pour VOCALOID1",
    ),
    UfDataFormatDescription(
        en = "UtaFormatix Data Format (v$UtaFormatixDataVersion)",
        ja = "UtaFormatix データ形式（v$UtaFormatixDataVersion）",
        zhCN = "UtaFormatix 数据格式（v$UtaFormatixDataVersion）",
        ru = "Формат данных UtaFormatix (v$UtaFormatixDataVersion)",
        fr = "Format de données UtaFormatix (v$UtaFormatixDataVersion)",
    ),
    StandardMidDescription(
        en = "Standard MIDI File",
        ja = "標準MIDIファイル",
        zhCN = "标准MIDI文件",
        ru = "Стандартный MIDI-файл",
        fr = "Fichier MIDI standard",
    ),
    VoiSonaFormatDescription(
        en = "Project for VoiSona",
        ja = "VoiSona プロジェクト",
        zhCN = "VoiSona 工程",
        ru = "Проект для VoiSona",
        fr = "Projet pour VoiSona",
    ),
    TlpFormatDescription(
        en = "Project for TuneLab",
        ja = "TuneLab プロジェクト",
        zhCN = "TuneLab 工程",
        ru = "Проект для TuneLab",
        fr = "Projet pour TuneLab",
    ),
    AssFormatDescription(
        en = "Subtitle file (ASS) for video players",
        ja = "動画プレイヤー用の ASS 字幕ファイル",
        zhCN = "用于视频播放器的 ASS 字幕文件",
        ru = "Файл субтитров (ASS) для видеоплееров",
        fr = "Fichier de sous-titres (ASS) pour lecteurs vidéo",
    ),
    LrcFormatDescription(
        en = "Lyric file (LRC) with timeline",
        ja = "タイムライン付きの LRC 歌詞ファイル",
        zhCN = "带时间轴的 LRC 歌词文件",
        ru = "Файл текста песни (LRC) с таймкодами",
        fr = "Fichier de paroles (LRC) avec chronologie",
    ),
    SrtFormatDescription(
        en = "Subtitle file (SRT) for video players",
        ja = "動画プレイヤー用の SRT 字幕ファイル",
        zhCN = "用于视频播放器的 SRT 字幕文件",
        ru = "Файл субтитров (SRT) для видеоплееров",
        fr = "Fichier de sous-titres (SRT) pour lecteurs vidéo",
    ),
    SvgFormatDescription(
        en = "SVG image of notes and pitch curves",
        ja = "ノートとピッチカーブの SVG 画像",
        zhCN = "音符与音高曲线的 SVG 图像",
        ru = "SVG-изображение нот и кривых высоты тона",
        fr = "Image SVG des notes et des courbes de hauteur",
    ),
    VogFormatDescription(
        en = "Project for Vogen",
        ja = "Vogen プロジェクト",
        zhCN = "Vogen 工程",
        ru = "Проект для Vogen",
        fr = "Projet pour Vogen",
    ),
    Y77FormatDescription(
        en = "Project for Yuan77",
        ja = "元七七プロジェクト",
        zhCN = "元七七工程",
        ru = "Проект для Yuan77",
        fr = "Projet pour Yuan77",
    ),
    VvprojFormatDescription(
        en = "Project for VOICEVOX",
        ja = "VOICEVOX プロジェクト",
        zhCN = "VOICEVOX 工程",
        ru = "Проект для VOICEVOX",
        fr = "Projet pour VOICEVOX",
    ),
    NnFormatDescription(
        en = "Project for NIAONiao",
        ja = "NIAONiao（袅袅）プロジェクト",
        zhCN = "袅袅虚拟歌手工程",
        ru = "Проект для NIAONiao",
        fr = "Projet pour NIAONiao",
    ),
    AispFormatDescription(
        en = "Project for AISingers Studio",
        ja = "AISingers Studio プロジェクト",
        zhCN = "AISingers Studio 工程",
        ru = "Проект для AISingers Studio",
        fr = "Projet pour AISingers Studio",
    ),
    MtpFormatDescription(
        en = "Project for MUTA",
        ja = "MUTA プロジェクト",
        zhCN = "MUTA 工程",
        ru = "Проект для MUTA",
        fr = "Projet pour MUTA",
    ),
    AceFormatDescription(
        en = "Project for ACE Studio",
        ja = "ACE Studio プロジェクト",
        zhCN = "ACE Studio 工程",
        ru = "Проект для ACE Studio",
        fr = "Projet pour ACE Studio",
    ),
    TssprjFormatDescription(
        en = "Project for VoiSona",
        ja = "VoiSona プロジェクト",
        zhCN = "VoiSona 工程",
        ru = "Проект для VoiSona",
        fr = "Projet pour VoiSona",
    ),
    TsmslnFormatDescription(
        en = "Project for VoiSona Mobile",
        ja = "VoiSona Mobile プロジェクト",
        zhCN = "VoiSona Mobile 工程",
        ru = "Проект для VoiSona Mobile",
        fr = "Projet pour VoiSona Mobile",
    ),
    VshpFormatDescription(
        en = "Project for VocalShifter (import only)",
        ja = "VocalShifter プロジェクト（インポートのみ）",
        zhCN = "VocalShifter 工程（仅导入）",
        ru = "Проект для VocalShifter (только импорт)",
        fr = "Projet pour VocalShifter (importation uniquement)",
    ),
    CcstFormatDescription(
        en = "Track file for CeVIO AI",
        ja = "CeVIO AI トラックファイル",
        zhCN = "CeVIO AI 轨道文件",
        ru = "Файл дорожки для CeVIO AI",
        fr = "Fichier de piste pour CeVIO AI",
    ),
    VxfFormatDescription(
        en = "Project for VX-β",
        ja = "VX-β プロジェクト",
        zhCN = "VX-β 工程",
        ru = "Проект для VX-β",
        fr = "Projet pour VX-β",
    ),
    VfpFormatDescription(
        en = "Project for VOX Factory",
        ja = "VOX Factory プロジェクト",
        zhCN = "VOX Factory 工程",
        ru = "Проект для VOX Factory",
        fr = "Projet pour VOX Factory",
    ),
    DsFormatDescription(
        en = "DiffSinger parameters file",
        ja = "DiffSinger パラメーターファイル",
        zhCN = "DiffSinger 参数文件",
        ru = "Файл параметров DiffSinger",
        fr = "Fichier de paramètres DiffSinger",
    ),
    VspxFormatDescription(
        en = "Project for VocalSharp",
        ja = "VocalSharp プロジェクト",
        zhCN = "VocalSharp 工程",
        ru = "Проект для VocalSharp",
        fr = "Projet pour VocalSharp",
    ),
    JsonFormatDescription(
        en = "OpenSVIP generic JSON file",
        ja = "OpenSVIP 汎用 JSON ファイル",
        zhCN = "OpenSVIP 通用 JSON 文件",
        ru = "Универсальный JSON-файл OpenSVIP",
        fr = "Fichier JSON générique OpenSVIP",
    ),
    TlpxFormatDescription(
        en = "Project for TuneLab",
        ja = "TuneLab プロジェクト",
        zhCN = "TuneLab 工程",
        ru = "Проект для TuneLab",
        fr = "Projet pour TuneLab",
    ),
    DspxFormatDescription(
        en = "DiffScope project file",
        ja = "DiffScope プロジェクトファイル",
        zhCN = "DiffScope 工程文件",
        ru = "Файл проекта DiffScope",
        fr = "Fichier de projet DiffScope",
    ),
    XvsqFormatDescription(
        en = "Project for Cadencii",
        ja = "Cadencii プロジェクト",
        zhCN = "Cadencii 工程",
        ru = "Проект для Cadencii",
        fr = "Projet pour Cadencii",
    ),
    Svip3FormatDescription(
        en = "Project for Netease Cloud Music X Studio",
        ja = "網易雲音楽 X Studio プロジェクト",
        zhCN = "网易云音乐·X Studio 工程",
        ru = "Проект для Netease Cloud Music X Studio",
        fr = "Projet pour Netease Cloud Music X Studio",
    ),
    AcepFormatDescription(
        en = "Project for ACE Studio",
        ja = "ACE Studio プロジェクト",
        zhCN = "ACE Studio 工程",
        ru = "Проект для ACE Studio",
        fr = "Projet pour ACE Studio",
    ),
    PsProjectFormatDescription(
        en = "Project for Pocket Singer",
        ja = "Pocket Singer プロジェクト",
        zhCN = "Pocket Singer 工程",
        ru = "Проект для Pocket Singer",
        fr = "Projet pour Pocket Singer",
    ),
    SvipFormatDescription(
        en = "Project for X Studio Singer",
        ja = "X Studio Singer プロジェクト",
        zhCN = "X Studio Singer 工程",
        ru = "Проект для X Studio Singer",
        fr = "Projet pour X Studio Singer",
    ),
    ExportButton(
        en = "Export",
        ja = "エクスポート",
        zhCN = "导出",
        ru = "Экспортировать",
        fr = "Exporter",
    ),
    RestartButton(
        en = "Back to the beginning",
        ja = "プロジェクトインポート画面に戻る",
        zhCN = "回到初始页面",
        ru = "Вернуться на главную",
        fr = "Retour au début",
    ),
    ExportNotificationPhonemeResetRequiredVSQ(
        en = "Phonemes of all notes were set to \"a\". Please reset them to make it sound correctly.",
        ja = "全てのノートの発音記号が\"a\"に設定されました。正確に発音させるには発音記号をリセットしてください。",
        zhCN = "所有音符的音素都被设为了\"a\"。请重置音素以使其正确发音。",
        ru =
            "Фонемы всех нот были установлены на \"a\"." +
                " Пожалуйста, сбросьте их, чтобы они звучали правильно.",
        fr =
            "Les phonèmes de toutes les notes ont été réglés sur \"a\"." +
                " Veuillez les réinitialiser pour que le son soit correct.",
    ),
    ExportNotificationPhonemeResetRequiredV4(
        en =
            "Phonemes of all notes were set to \"a\"." +
                " Please use \"Lyrics\" -> \"Convert Phonemes\" in the menu of VOCALOID4 to reset them.",
        ja =
            "全てのノートの発音記号が\"a\"に設定されました。" +
                "VOCALOID4のメニューから「歌詞」->「発音記号変換」機能で発音記号をリセットしてください。",
        zhCN = "所有音符的音素都被设为了\"a\"。请使用VOCALOID4菜单中的「歌词」->「音位变换」功能来重置音素。",
        ru =
            "Фонемы всех нот были установлены на \"a\"." +
                " Пожалуйста, воспользуйтесь \"Lyrics\" -> \"Convert Phonemes\" в меню VOCALOID4 чтобы сбросить их.",
        fr =
            "Les phonèmes de toutes les notes ont été réglés sur \"a\"." +
                " Veuillez utiliser \"Lyrics\" -> \"Convert Phonemes\" dans le menu de VOCALOID4 pour les réinitialiser.",
    ),
    ExportNotificationPhonemeResetRequiredV5(
        en =
            "Phonemes of all notes were set to \"a\". Please use \"Job\" -> \"Convert Phonemes to Match Languages\"" +
                " in the menu of VOCALOID5 to reset them.",
        ja =
            "全てのノートの発音記号が\"a\"に設定されました。" +
                "VOCALOID5のメニューから「ジョブ」->「発音記号を言語に合わせて変換」機能で発音記号をリセットしてください。",
        zhCN = "所有音符的音素都被设为了\"a\"。请使用VOCALOID5菜单中的「任务」->「发音符号匹配」功能来重置音素。",
        ru =
            "Фонемы всех нот были установлены на \"a\"." +
                " Пожалуйста, воспользуйтесь \"Job\" -> \"Convert Phonemes to Match Languages\"" +
                " в меню VOCALOID5 чтобы сбросить их.",
        fr =
            "Les phonèmes de toutes les notes ont été réglés sur \"a\". Veuillez utiliser \"Job\" ->" +
                " \"Convert Phonemes to Match Languages\" dans le menu de VOCALOID5 pour les réinitialiser.",
    ),
    ExportNotificationPhonemeResetRequiredV7(
        en =
            "Phonemes of all notes were set to \"a\". Please use \"Job\" -> \"Convert Phonemes to Match Language\"" +
                " in the menu of VOCALOID7 to reset them.",
        ja =
            "全てのノートの発音記号が\"a\"に設定されました。" +
                "VOCALOID7のメニューから「ジョブ」->「発音記号を言語に合わせて変換」機能で発音記号をリセットしてください。",
        zhCN = "所有音符的音素都被设为了\"a\"。请使用VOCALOID7菜单中的「任务」->「发音符号匹配」功能来重置音素。",
        ru =
            "Фонемы всех нот были установлены на \"a\"." +
                " Пожалуйста, воспользуйтесь \"Job\" -> \"Convert Phonemes to Match Language\"" +
                " в меню VOCALOID7 чтобы сбросить их.",
        fr =
            "Les phonèmes de toutes les notes ont été réglés sur \"a\". Veuillez utiliser \"Job\" ->" +
                " \"Convert Phonemes to Match Language\" dans le menu de VOCALOID7 pour les réinitialiser.",
    ),
    ExportNotificationTimeSignatureIgnored(
        en = "Could not convert time signatures to the target format.",
        ja = "拍子記号を出力することができませんでした。",
        zhCN = "未能将节拍记号导出到目标格式。",
        ru = "Не удалось преобразовать временные сигнатуры в целевой формат.",
        fr = "Impossible de convertir les signatures rythmiques au format cible.",
    ),
    ExportNotificationPitchDataExported(
        en =
            "Some pitch parameters were exported. For a higher reproduction accuracy," +
                " you may need to turn off pitch transition and vibrato settings in the target editor.",
        ja =
            "ピッチパラメータが出力されました。出力側のエディターでピッチ推移やビブラートなどの設定を削除することで、より高い精度でピッチを" +
                "再現できる場合があります。",
        zhCN = "导出了部分音高参数。为获得更高的还原精度，您可能需要在目标编辑器中关闭音高过渡和颤音设置。",
        ru =
            "Некоторые параметры высоты тона были экспортированы. Для более высокой точности " +
                "воспроизведения вам может потребоваться отключить переходы высоты тона " +
                "и вибрато в целевом редакторе.",
        fr =
            "Certains paramètres de hauteur ont été exportés. Pour une plus grande précision," +
                " vous devrez peut-être désactiver les paramètres de transition de hauteur" +
                " et de vibrato dans l'éditeur cible.",
    ),
    ExportNotificationDataOverLengthLimitIgnored(
        en =
            "Data exceeding the length limit was ignored." +
                " Please check whether the output contains all the data you intended.",
        ja =
            "一部のデータが長さ制限を超えているため、すべてのデータを出力することができませんでした。意図したデータが出力結果にすべて" +
                "入っているかどうかを確認してください。",
        zhCN = "部分超出长度限制的数据已被忽略，请检查导出结果是否包含了您所需的全部数据。",
        ru =
            "Данные, превышающие ограничение по длине, были проигнорированы. Пожалуйста, проверьте," +
                " содержит ли результат все нужные вам данные.",
        fr =
            "Les données dépassant la limite de longueur ont été ignorées." +
                " Veuillez vérifier que l'export contient bien toutes les données prévues.",
    ),
    SlightRestsFilling(
        en = "Fill short rests",
        ja = "短い休符を埋める",
        zhCN = "填充短休止符",
        ru = "Заполнить короткие паузы",
        fr = "Combler les silences courts",
    ),
    SlightRestsFillingDescription(
        en = "Extend each note to fill the short rest before the next note",
        ja = "ノート同士の間に短い休符が挟まっている場合、前のノートを伸ばして隙間を埋めます",
        zhCN = "当音符之间存在较短的休止符时，将前一个音符延长以填补间隙",
        ru = "Продлевать ноту, чтобы заполнить короткую паузу перед следующей нотой",
        fr = "Prolonger la note pour combler le court silence qui la sépare de la suivante.",
    ),
    SlightRestsFillingThresholdLabel(
        en = "Maximum length to fill (exclusive)",
        ja = "長さが入力値未満の場合処理",
        zhCN = "适用该处理的最大长度（不含）",
        ru = "Максимальная длина для заполнения (не включительно)",
        fr = "Longueur maximale à combler (exclusive)",
    ),
    SlightRestsFillingThresholdItem(
        en = "1/{{denominator}} note",
        ja = "{{denominator}}分音符",
        zhCN = "{{denominator}}分音符",
        ru = "1/{{denominator}} ноты",
        fr = "1/{{denominator}} note",
    ),
    UseSimpleImport(
        en = "Simple Import",
        ja = "シンプルインポート",
        zhCN = "简单导入",
        ru = "Простой импорт",
        fr = "Importation simple",
    ),
    UseSimpleImportDescription(
        en = "Ignore detailed parameters to speed up importing",
        ja = "パラメータをインポートしないことで、より早くインポートする",
        zhCN = "忽略细节参数以加快导入速度",
        ru = "Игнорировать подробные параметры для ускорения импорта",
        fr = "Ignorer les paramètres détaillés pour accélérer l'importation",
    ),
    UseMultipleMode(
        en = "Batch conversion",
        ja = "一括変換",
        zhCN = "批量转换",
        ru = "Пакетное преобразование",
        fr = "Conversion par lots",
    ),
    UseMultipleModeDescription(
        en = "Convert multiple files at once. Each file will be saved as a separate project.",
        ja = "複数のファイルを一度に変換します。各ファイルは別々のプロジェクトとして保存されます。",
        zhCN = "一次性转换多个文件。每个文件将单独保存为一个工程。",
        ru = "Преобразовать несколько файлов одновременно. Каждый файл будет сохранён как отдельный проект.",
        fr =
            "Convertir plusieurs fichiers en même temps. " +
                "Chaque fichier sera enregistré séparément en tant que projet.",
    ),
    MultipleModeForMultipleFileFormatWarningTitle(
        en = "You are using batch conversion mode",
        ja = "一括変換モードを使用しています",
        zhCN = "您正在使用批量转换模式",
        ru = "Вы используете режим пакетного преобразования",
        fr = "Vous utilisez le mode de conversion par lots",
    ),
    MultipleModeForMultipleFileFormatWarningDescription(
        en =
            "In batch conversion mode, each file is saved as a separate project and files are not merged.\n" +
                "You are importing a format that does not support multiple tracks.\n" +
                "Please make sure you do not want to merge the input tracks before continuing.\n" +
                "If you do not want to use this mode, " +
                "return to the Import page and turn off the \"Batch conversion\" option.",
        ja =
            "一括変換モードでは、各ファイルはマージされずに別々のプロジェクトとして保存されます。\n" +
                "現在、複数トラックをサポートしていない形式でこのモードを使用しています。\n" +
                "入力トラックをマージしないことを確認してから続行してください。\n" +
                "このモードを使用しない場合は、インポート画面に戻って「一括変換」オプションをオフにしてください。",
        zhCN =
            "在批量转换模式下，每个文件都会单独保存为一个工程，不会相互合并。\n" +
                "您当前导入的格式不支持多轨道。\n" +
                "请确认您不需要合并输入的轨道后再继续。\n" +
                "如果您不想使用此模式，请返回导入页面并关闭“批量转换”选项。",
        ru =
            "В режиме пакетного преобразования каждый файл сохраняется как отдельный проект, файлы не объединяются.\n" +
                "Сейчас используется формат импорта, который не поддерживает несколько дорожек.\n" +
                "Перед продолжением убедитесь, что вам не нужно объединять входные дорожки.\n" +
                "Если вы не хотите использовать этот режим, " +
                "вернитесь на страницу импорта и отключите опцию \"Пакетное преобразование\".",
        fr =
            "En mode de conversion par lots, chaque fichier est enregistré comme un projet séparé, sans fusion.\n" +
                "Vous importez actuellement un format qui ne prend pas en charge plusieurs pistes.\n" +
                "Assurez-vous que vous ne souhaitez pas fusionner les pistes importées avant de continuer.\n" +
                "Si vous ne voulez pas utiliser ce mode, " +
                "revenez à la page d'importation et désactivez l'option \"Conversion par lots\".",
    ),
    AppTagline(
        en = "Singing voice synthesis project converter",
        ja = "歌唱合成ソフトウェアのプロジェクト変換ツール",
        zhCN = "歌声合成工程格式转换工具",
        ru = "Конвертер проектов для синтезаторов пения",
        fr = "Convertisseur de projets de synthèse chantée",
    ),
    LocalProcessingLabel(
        en = "Runs locally in your browser",
        ja = "ブラウザ内でローカル処理",
        zhCN = "全部在浏览器本地完成",
        ru = "Работает локально в браузере",
        fr = "Fonctionne localement dans votre navigateur",
    ),
    SwitchToDarkModeTooltip(
        en = "Switch to dark mode",
        ja = "ダークモードに切り替え",
        zhCN = "切换为深色模式",
        ru = "Переключить на тёмную тему",
        fr = "Passer en mode sombre",
    ),
    SwitchToLightModeTooltip(
        en = "Switch to light mode",
        ja = "ライトモードに切り替え",
        zhCN = "切换为浅色模式",
        ru = "Переключить на светлую тему",
        fr = "Passer en mode clair",
    ),
    ChooseFilesButton(
        en = "Choose files",
        ja = "ファイルを選ぶ",
        zhCN = "选择文件",
        ru = "Выбрать файлы",
        fr = "Choisir des fichiers",
    ),
    SupportedFormatsLabel(
        en = "Supported formats",
        ja = "対応フォーマット",
        zhCN = "支持格式",
        ru = "Поддерживаемые форматы",
        fr = "Formats pris en charge",
    ),
    ShowAllFormats(
        en = "Show all {{count}} formats",
        ja = "すべての {{count}} 形式を表示",
        zhCN = "显示全部 {{count}} 种格式",
        ru = "Показать все {{count}} форматов",
        fr = "Afficher les {{count}} formats",
    ),
    ShowFewerFormats(
        en = "Show fewer formats",
        ja = "表示を減らす",
        zhCN = "收起格式列表",
        ru = "Свернуть список",
        fr = "Réduire la liste",
    ),
    ImportOptionsLabel(
        en = "Import options",
        ja = "インポート設定",
        zhCN = "导入选项",
        ru = "Параметры импорта",
        fr = "Options d'importation",
    ),
    SearchFormatsPlaceholder(
        en = "Search by name or extension...",
        ja = "名前または拡張子で検索...",
        zhCN = "按名称或扩展名搜索...",
        ru = "Поиск по названию или расширению...",
        fr = "Rechercher par nom ou extension...",
    ),
    NoMatchingFormats(
        en = "No matching formats",
        ja = "該当する形式がありません",
        zhCN = "没有匹配的格式",
        ru = "Нет подходящих форматов",
        fr = "Aucun format correspondant",
    ),
    ImportedProjectsLabel(
        en = "{{count}} project(s) loaded",
        ja = "{{count}} 個のプロジェクトを読み込みました",
        zhCN = "已载入 {{count}} 个工程",
        ru = "Загружено проектов: {{count}}",
        fr = "{{count}} projet(s) chargé(s)",
    ),
    ConversionRouteLabel(
        en = "Conversion route",
        ja = "変換ルート",
        zhCN = "转换路线",
        ru = "Маршрут конвертации",
        fr = "Parcours de conversion",
    ),
    ActiveOptionsLabel(
        en = "{{count}} options enabled",
        ja = "{{count}} 件のオプションを有効化",
        zhCN = "已启用 {{count}} 项设置",
        ru = "Активных параметров: {{count}}",
        fr = "{{count}} option(s) activée(s)",
    ),
    ExportFilesLabel(
        en = "Generated files",
        ja = "生成されたファイル",
        zhCN = "生成的文件",
        ru = "Созданные файлы",
        fr = "Fichiers générés",
    ),
    ExportSuccessSubtitle(
        en = "Your project has been converted and is ready to download.",
        ja = "プロジェクトの変換が完了しました。ダウンロードできます。",
        zhCN = "工程转换完成，可以下载了。",
        ru = "Проект сконвертирован и готов к загрузке.",
        fr = "Votre projet a été converti et est prêt à être téléchargé.",
    ),
    DownloadFileTooltip(
        en = "Download this file",
        ja = "このファイルをダウンロード",
        zhCN = "下载此文件",
        ru = "Скачать этот файл",
        fr = "Télécharger ce fichier",
    ),
    BackButton(
        en = "Back",
        ja = "戻る",
        zhCN = "上一步",
        ru = "Назад",
        fr = "Retour",
    ),
    ;

    fun get(language: Language): String =
        when (language) {
            English -> en
            French -> fr
            Japanese -> ja
            SimplifiedChinese -> zhCN
            Russian -> ru
        }
}

fun string(
    key: Strings,
    vararg params: Pair<String, String>,
): String {
    val options = object {}.asDynamic()
    params.forEach { (key, value) ->
        options[key] = value
    }
    return i18next.t(key.name, options) as String
}
