package com.betta.system.service.impl;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.error.Mark;
import org.yaml.snakeyaml.error.YAMLException;
import org.yaml.snakeyaml.events.AliasEvent;
import org.yaml.snakeyaml.events.CollectionEndEvent;
import org.yaml.snakeyaml.events.CollectionStartEvent;
import org.yaml.snakeyaml.events.Event;
import org.yaml.snakeyaml.events.MappingStartEvent;
import org.yaml.snakeyaml.events.ScalarEvent;
import org.yaml.snakeyaml.nodes.Tag;
import com.betta.common.exception.ServiceException;

/** 按原文位置处理文件头中的笔记颜色，保留其他 YAML 属性、注释和换行。 */
final class NoteColorMetadata
{
    static final String DEFAULT_COLOR = "slate";
    private static final Set<String> COLORS = Set.of("sage", "amber", "lavender", "rose", DEFAULT_COLOR, "teal");
    private static final String KEY = "betta-color";
    // 区分应用生成的空文件头与用户原来就有的空 YAML 头，二者还原给编辑器时不同。
    private static final String GENERATED = " # betta";
    private static final Pattern OPEN = Pattern.compile("\\A\uFEFF?---[\\t ]*(\\r\\n|\\n|\\r)");
    private static final Pattern CLOSE = Pattern.compile("(?m)^(?:---|\\.\\.\\.)[\\t ]*(?:\\r\\n|\\n|\\r|\\z)");
    private static final Pattern NEWLINE = Pattern.compile("\\r\\n|\\n|\\r");
    private static final Pattern NODE_PROPERTIES = Pattern.compile("(?:(?:&[^\\s,\\[\\]{}]+|!(?:<[^>]+>|[^\\s,\\[\\]{}]*))\\s+)+");
    private static final Pattern NEXT_COMMA = Pattern.compile("\\s*, ?");
    private static final Pattern PREVIOUS_COMMA = Pattern.compile(",\\s*\\z");

    private final String header;
    private final String editableHeader;
    private final String body;
    private final String storedColor;
    /** 导入属性依赖 YAML 锚点或非文本类型时，没有可独立替换的颜色位置。 */
    private final ColorSlot colorSlot;

    private NoteColorMetadata(String header, String editableHeader, String body, String storedColor,
            ColorSlot colorSlot)
    {
        this.header = header;
        this.editableHeader = editableHeader;
        this.body = body;
        this.storedColor = storedColor;
        this.colorSlot = colorSlot;
    }

    static boolean isSupported(String color)
    {
        return color != null && COLORS.contains(color);
    }

    String color()
    {
        return storedColor == null ? DEFAULT_COLOR : storedColor;
    }

    String editableContent()
    {
        // 未识别的导入属性仍按原文交给编辑器；即使首次选色替换它，旧草稿的正文版本也不会失效。
        return (storedColor == null ? header : editableHeader) + body;
    }

    String versionContent()
    {
        return editableHeader + body;
    }

    String withColor(String color)
    {
        if (color.equals(storedColor))
        {
            return header + body;
        }
        if (colorSlot == null)
        {
            throw new ServiceException("笔记颜色属性包含 YAML 锚点或非文本类型，请先调整该属性");
        }
        String updated = colorSlot.before() + color + colorSlot.after() + body;
        if (!matchesColorAndVersion(updated, color))
        {
            throw new ServiceException("无法在保留原有笔记内容的情况下更新颜色");
        }
        return updated;
    }

    /** 重新读取实际字段并核对正文版本，避免导入格式或别名变化导致误写。 */
    private boolean matchesColorAndVersion(String updated, String color)
    {
        NoteColorMetadata result = parse(updated);
        return color.equals(result.storedColor) && versionContent().equals(result.versionContent());
    }

    /** 保存正文时合并磁盘当前颜色，尽量保留原属性的排版和注释。 */
    String withEditableContent(String content)
    {
        if (storedColor == null)
        {
            return content;
        }
        NoteColorMetadata draft = parse(content);
        if (draft.header.equals(editableHeader))
        {
            return header + draft.body;
        }
        Matcher open = OPEN.matcher(draft.header);
        // 草稿已带颜色时仍按原字段替换，避免重复插入或绕过锚点和类型保护。
        if (colorSlot == null || colorSlot.property() == null || draft.colorSlot == null
                || !draft.header.equals(draft.editableHeader) || !open.find())
        {
            return draft.withColor(storedColor);
        }
        String separator = open.group(1);
        int start = colorSlot.offset();
        int end = start + header.length() - editableHeader.length();
        // 任一侧未动即可按原位置插回，包含流映射的分隔符或整行注释，换行跟随草稿。
        String prefix = NEWLINE.matcher(header.substring(0, start)).replaceAll(separator);
        String suffix = NEWLINE.matcher(header.substring(end)).replaceAll(separator);
        int offset = draft.header.startsWith(prefix) ? prefix.length()
                : draft.header.endsWith(suffix) ? draft.header.length() - suffix.length() : -1;
        if (offset >= 0)
        {
            String removed = NEWLINE.matcher(header.substring(start, end)).replaceAll(separator);
            String updated = draft.header.substring(0, offset) + removed + draft.header.substring(offset) + draft.body;
            if (draft.matchesColorAndVersion(updated, storedColor))
            {
                return updated;
            }
        }
        // 两侧同时编辑时复用草稿的插入位置、缩进和分隔符，旧属性不能独立复用时再写入颜色值。
        ColorSlot slot = draft.colorSlot;
        String property = NEWLINE.matcher(colorSlot.property()).replaceAll(separator);
        String updated = slot.before().substring(0, slot.offset()) + property + slot.after() + draft.body;
        return draft.matchesColorAndVersion(updated, storedColor) ? updated : draft.withColor(storedColor);
    }

    /** 收藏列表仅打开文件头，普通 Markdown 文件首行即可确定默认色。 */
    static String readColor(Path file) throws IOException
    {
        try (BufferedReader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8))
        {
            String first = reader.readLine();
            if (first == null || !OPEN.matcher(first + "\n").matches())
            {
                return DEFAULT_COLOR;
            }
            StringBuilder header = new StringBuilder(first).append('\n');
            String line;
            while ((line = reader.readLine()) != null)
            {
                header.append(line).append('\n');
                if (CLOSE.matcher(line).matches())
                {
                    return parse(header.toString()).color();
                }
            }
            return DEFAULT_COLOR;
        }
    }

    static NoteColorMetadata parse(String text)
    {
        String bom = text.startsWith("\uFEFF") ? "\uFEFF" : "";
        Matcher open = OPEN.matcher(text);
        Matcher close = CLOSE.matcher(text);
        if (open.find() && close.find(open.end()))
        {
            String yaml = text.substring(open.end(), close.start());
            try
            {
                Layout layout = layout(yaml);
                if (layout != null)
                {
                    return parseHeader(text, open.end(), close.end(), yaml, layout, open.group(1), bom);
                }
            }
            catch (YAMLException ignored)
            {
                // Markdown 水平线之间不一定是合法属性；这种内容按原正文整体保留。
            }
        }
        Matcher newline = NEWLINE.matcher(text);
        String separator = newline.find() ? newline.group() : "\n";
        return new NoteColorMetadata(bom, bom, text.substring(bom.length()), null,
                new ColorSlot(bom + "---" + separator, GENERATED + separator + "---" + separator));
    }

    /** offset 为隐藏或插入属性的位置，property 不含行首缩进及流映射逗号。 */
    private record ColorSlot(String before, String after, int offset, String property)
    {
        ColorSlot(String prefix, String after)
        {
            this(prefix + KEY + ": ", after, prefix.length(), null);
        }
    }

    private record Field(Mark start, Mark end, String value, boolean writable, boolean blockCollection) {}

    private record Layout(MappingStartEvent mapping, Mark firstKey, Field colorKey, Field colorValue) {}

    /** 只读取 YAML 语法事件。别名、引号和嵌套属性都按原位置处理，不反序列化用户对象。 */
    private static Layout layout(String yaml)
    {
        Iterator<Event> events = new Yaml().parse(new StringReader(yaml)).iterator();
        events.next(); // StreamStart
        if (events.next().is(Event.ID.StreamEnd))
        {
            return new Layout(null, null, null, null);
        }
        if (!(events.next() instanceof MappingStartEvent mapping))
        {
            return null;
        }
        Map<String, String> anchors = new HashMap<>();
        if (mapping.getAnchor() != null)
        {
            anchors.put(mapping.getAnchor(), null);
        }
        Field colorKey = null;
        Field colorValue = null;
        Event next = events.next();
        Mark firstKey = next.is(Event.ID.MappingEnd) ? null : next.getStartMark();
        while (!next.is(Event.ID.MappingEnd))
        {
            Field key = readField(next, events, anchors);
            Field value = readField(events.next(), events, anchors);
            if (KEY.equals(key.value()))
            {
                colorKey = key;
                colorValue = value;
            }
            next = events.next();
        }
        events.next(); // DocumentEnd
        return events.next().is(Event.ID.StreamEnd) ? new Layout(mapping, firstKey, colorKey, colorValue) : null;
    }

    /** 跨过整个嵌套值，确保子映射和多行正文中的同名字段不会覆盖顶层属性。 */
    private static Field readField(Event first, Iterator<Event> events, Map<String, String> anchors)
    {
        int depth = 0;
        Event event = first;
        Mark contentEnd = first.getEndMark();
        String value = null;
        boolean blockCollection = first instanceof CollectionStartEvent collection && !collection.isFlow();
        boolean writable = true;
        while (true)
        {
            if (event instanceof ScalarEvent scalar)
            {
                boolean stringTag = scalar.getTag() == null || Tag.STR.getValue().equals(scalar.getTag());
                if (scalar.getAnchor() != null)
                {
                    anchors.put(scalar.getAnchor(), stringTag ? scalar.getValue() : null);
                    writable = false;
                }
                if (event == first)
                {
                    value = stringTag ? scalar.getValue() : null;
                    writable &= stringTag;
                }
            }
            else if (event instanceof AliasEvent alias)
            {
                if (!anchors.containsKey(alias.getAnchor()))
                {
                    throw new YAMLException("笔记文件头引用了不存在的 YAML 锚点");
                }
                if (event == first)
                {
                    value = anchors.get(alias.getAnchor());
                }
            }
            if (event instanceof CollectionStartEvent collection)
            {
                if (collection.getAnchor() != null)
                {
                    anchors.put(collection.getAnchor(), null);
                    writable = false;
                }
                if (event == first && collection.getTag() != null)
                {
                    writable = false;
                }
                depth++;
            }
            else if (event instanceof CollectionEndEvent)
            {
                depth--;
            }
            // 块集合的结束事件位于后继字段前，是零宽的缩进边界；只有真实值或流集合的闭括号属于本字段。
            if (!(event instanceof CollectionEndEvent) || event.getStartMark().getIndex() < event.getEndMark().getIndex())
            {
                contentEnd = event.getEndMark();
            }
            if (depth == 0)
            {
                return new Field(first.getStartMark(), contentEnd, value, writable, blockCollection);
            }
            event = events.next();
        }
    }

    private static NoteColorMetadata parseHeader(String text, int yamlStart, int headerEnd, String yaml,
            Layout layout, String separator, String bom)
    {
        String header = text.substring(0, headerEnd);
        String body = text.substring(headerEnd);
        boolean flow = layout.mapping() != null && layout.mapping().isFlow();
        if (layout.colorKey() != null)
        {
            if (!layout.colorKey().writable() || !layout.colorValue().writable())
            {
                // 子树中的锚点可能被后面的别名使用或遮蔽同名锚点。保留整段原文，正文仍可正常保存。
                String stored = layout.colorValue().value();
                return new NoteColorMetadata(header, header, body, isSupported(stored) ? stored : null, null);
            }
            return existingColor(header, body, yaml, yamlStart, layout, flow, separator, bom);
        }
        if (flow)
        {
            int brace = position(yaml, yamlStart, layout.mapping().getEndMark());
            return new NoteColorMetadata(header, header, body, null, new ColorSlot(header.substring(0, brace),
                    (layout.firstKey() == null ? "" : ", ") + header.substring(brace)));
        }
        int insertion = yamlStart;
        String indent = "";
        if (layout.firstKey() != null)
        {
            Mark start = layout.mapping().getEndMark();
            insertion = position(yaml, yamlStart, start) - start.getColumn();
            indent = " ".repeat(start.getColumn());
        }
        return new NoteColorMetadata(header, header, body, null, new ColorSlot(header.substring(0, insertion) + indent,
                separator + header.substring(insertion)));
    }

    private static NoteColorMetadata existingColor(String header, String body, String yaml, int yamlStart,
            Layout layout, boolean flow, String separator, String bom)
    {
        Field value = layout.colorValue();
        int start = position(yaml, yamlStart, layout.colorKey().start());
        int valueStart = position(yaml, yamlStart, value.start());
        int valueEnd = position(yaml, yamlStart, value.end());
        // 多行标量的结束位置可能包含尾部换行。保留这些分隔字符，避免吞掉下一行或改变原来的换行风格。
        while (valueEnd > valueStart && Character.isWhitespace(header.charAt(valueEnd - 1)))
        {
            valueEnd--;
        }
        String color = value.value();
        String stored = isSupported(color) ? color : null;
        int removeStart = start;
        int removeEnd = valueEnd;
        if (flow)
        {
            Matcher nextComma = NEXT_COMMA.matcher(header).region(valueEnd, header.length());
            Matcher previousComma = PREVIOUS_COMMA.matcher(header).region(yamlStart, start);
            if (nextComma.lookingAt())
            {
                removeEnd = nextComma.end();
            }
            else if (previousComma.find())
            {
                removeStart = previousComma.start();
            }
        }
        else
        {
            while (removeStart > yamlStart && !isLineBreak(header.charAt(removeStart - 1)))
            {
                removeStart--;
            }
            if (removeEnd == valueStart || !isLineBreak(header.charAt(removeEnd - 1)))
            {
                Matcher newline = NEWLINE.matcher(header);
                if (newline.find(removeEnd))
                {
                    removeEnd = newline.end();
                }
            }
        }
        String editable = header.substring(0, removeStart) + header.substring(removeEnd);
        if (yaml.equals(KEY + ": " + color + GENERATED + separator))
        {
            editable = bom;
        }
        Matcher properties = NODE_PROPERTIES.matcher(header).region(valueStart, valueEnd);
        if (properties.lookingAt())
        {
            valueStart = properties.end();
        }
        String valueText = header.substring(valueStart, valueEnd);
        String quote = valueText.startsWith("\"") || valueText.startsWith("'") ? valueText.substring(0, 1) : "";
        String space = header.charAt(valueStart - 1) == ':' ? " " : "";
        Mark keyStart = layout.colorKey().start();
        if (value.blockCollection() && value.start().getLine() > keyStart.getLine()
                && value.start().getColumn() <= keyStart.getColumn())
        {
            // YAML 允许序列与属性键同列，换成换行标量时要将它缩进到属性下方。
            space = " ".repeat(keyStart.getColumn() + 2 - value.start().getColumn());
        }
        String beforeColor = header.substring(0, valueStart) + space + quote;
        String afterColor = quote + header.substring(valueEnd);
        String property = null;
        if (stored != null && !editable.equals(bom))
        {
            // 仅在无法原位恢复时使用独立属性，避免引用已删除或尚未定义的别名来源。
            String key = header.startsWith("*", start)
                    ? KEY + header.substring(position(yaml, yamlStart, layout.colorKey().end()), valueStart)
                    : header.substring(start, valueStart);
            String literal = valueText.startsWith("*") ? stored : valueText;
            property = key + literal + (flow ? "" : header.substring(valueEnd, removeEnd).stripTrailing());
        }
        return new NoteColorMetadata(header, editable, body, stored,
                new ColorSlot(beforeColor, afterColor, removeStart, property));
    }

    private static boolean isLineBreak(char c)
    {
        return c == '\n' || c == '\r';
    }

    private static int position(String yaml, int start, Mark mark)
    {
        // SnakeYAML 的偏移以 Unicode 码点计数，Java 的 substring 以 UTF-16 单元计数。
        return start + yaml.offsetByCodePoints(0, mark.getIndex());
    }
}
