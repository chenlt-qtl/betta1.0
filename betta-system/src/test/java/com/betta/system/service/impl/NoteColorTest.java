package com.betta.system.service.impl;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;
import com.betta.common.config.RuoYiConfig;
import com.betta.common.exception.ServiceException;
import com.betta.system.domain.note.NoteContent;
import com.betta.system.domain.note.NoteTreeNode;

/** 笔记文件颜色、编辑版本与收藏联动的回归入口。 */
public class NoteColorTest
{
    private static final String USER = "note-color";

    /** 独立临时 vault 中运行全部场景。 */
    public static void main(String[] args) throws Exception
    {
        Path profile = Files.createTempDirectory("betta-note-color-");
        try
        {
            new RuoYiConfig().setProfile(profile.toString());
            Path vault = Files.createDirectories(profile.resolve("notes").resolve(USER));
            colorFollowsFile(vault);
            editsAreIndependent(vault);
            headerEditsKeepColorProperty(vault);
            importedUnknownColorKeepsOpenDraft(vault);
            importedBlockColorsKeepSiblingFields(vault);
            protectsAnchorsAndTypedValues(vault);
            preservesMarkdownAndYaml();
            favoriteReadFailureKeepsEntry(vault);
            System.out.println("笔记颜色与收藏回归通过");
        }
        finally
        {
            try (Stream<Path> paths = Files.walk(profile))
            {
                for (Path path : paths.sorted(Comparator.reverseOrder()).toList())
                {
                    Files.deleteIfExists(path);
                }
            }
        }
    }

    private static void colorFollowsFile(Path vault) throws Exception
    {
        NoteFileServiceImpl service = new NoteFileServiceImpl();
        String first = "计划/1. 问题.md";
        String second = "总结/1. 问题.md";
        service.create(USER, first, "file", "第一篇");
        service.create(USER, second, "file", "第二篇");
        service.favorite(USER, first, true);
        equal("slate", service.readContent(USER, first).getColor());
        equal("slate", service.favorites(USER).get(0).getColor());
        equal("第一篇", Files.readString(vault.resolve(first)));
        NoteTreeNode updated = service.updateColor(USER, first, "slate");
        equal(first, updated.getPath());
        equal("slate", updated.getColor());
        check(Files.readString(vault.resolve(first)).contains("betta-color: slate"));
        service.updateColor(USER, first, "amber");
        service.updateColor(USER, second, "rose");
        FileTime timestamp = Files.getLastModifiedTime(vault.resolve(first));
        service.updateColor(USER, first, "amber");
        equal(timestamp, Files.getLastModifiedTime(vault.resolve(first)));
        service.favorite(USER, second, true);
        equal(List.of("amber", "rose"), service.favorites(USER).stream().map(NoteTreeNode::getColor).toList());
        service.favorite(USER, first, false);
        service.favorite(USER, first, true);
        service.rename(USER, first, "计划/问.md");
        service.move(USER, List.of("计划/问.md"), "总结");
        equal("amber", new NoteFileServiceImpl().readContent(USER, "总结/问.md").getColor());
        equal(List.of("rose", "amber"), service.favorites(USER).stream().map(NoteTreeNode::getColor).toList());
        // 单独带走原始文件也能读到颜色，验证来源确实是文件属性。
        Path anotherVault = Files.createDirectory(vault.resolveSibling("second-vault"));
        Files.copy(vault.resolve("总结/问.md"), anotherVault.resolve("重命名的副本.md"));
        equal("amber", service.readContent("second-vault", "重命名的副本.md").getColor());
        expectRejected(() -> service.updateColor(USER, second, "magenta"));
        expectRejected(() -> service.updateColor(USER, "不存在.md", "sage"));
        equal("rose", service.readContent(USER, second).getColor());
    }

    private static void editsAreIndependent(Path vault) throws Exception
    {
        NoteFileServiceImpl service = new NoteFileServiceImpl();
        String path = "草稿.md";
        String initial = "\uFEFF---\r\ntitle: 跟进 📝\r\ntags: [一, 二] # 保留\r\n---\r\n第一版\r\n";
        service.create(USER, path, "file", initial);
        NoteContent draft = service.readContent(USER, path);
        service.updateColor(USER, path, "lavender");
        equal(draft.getHash(), service.readContent(USER, path).getHash());
        check(service.manifest(USER).stream().filter(entry -> path.equals(entry.getPath()))
                .noneMatch(entry -> draft.getHash().equals(entry.getHash())));
        String edited = initial.replace("第一版", "草稿的更新");
        NoteContent saved = service.saveContent(USER, path, edited, draft.getHash());
        equal(edited, saved.getContent());
        equal("lavender", saved.getColor());
        service.updateColor(USER, path, "teal");
        equal(edited, service.readContent(USER, path).getContent());
        expectRejected(() -> service.saveContent(USER, path, "过期的正文", draft.getHash()));
        String raw = Files.readString(vault.resolve(path));
        equal(edited, raw.replace("betta-color: teal\r\n", ""));
        check(service.search(USER, "betta-color").isEmpty());

        // 两个写请求按任意顺序取得同一笔记锁，都应保留两个结果。
        String latest = saved.getHash();
        CompletableFuture.allOf(
                CompletableFuture.runAsync(() -> service.updateColor(USER, path, "rose")),
                CompletableFuture.runAsync(() -> service.saveContent(USER, path, edited + "附记", latest))).join();
        NoteContent after = service.readContent(USER, path);
        equal("rose", after.getColor());
        equal(edited + "附记", after.getContent());
    }

    private static void headerEditsKeepColorProperty(Path vault) throws Exception
    {
        NoteFileServiceImpl service = new NoteFileServiceImpl();
        String[] headers = {
                "title: 原标题 🐳\r\nbetta-color: 'rose' # 项目分类\r\ntags: [一, 二]",
                "  'betta-color': !!str \"rose\" # 标签\r\n  title: 原标题",
                "betta-color: |- # 仅有颜色属性\r\n  rose",
                "{title: 原标题, 'betta-color': \"rose\"}",
                "palette: &chosen rose\r\nbetta-color: *chosen # 主题\r\ntitle: 原标题"
        };
        for (int index = 0; index < headers.length; index++)
        {
            String path = "文件头编辑" + index + ".md";
            String raw = "\uFEFF---\r\n" + headers[index] + "\r\n---\r\n正文\r\nbetta-color: 仅是文字";
            service.create(USER, path, "file", raw);
            NoteContent draft = service.readContent(USER, path);
            String separator = index == 1 ? "\r\n" : "\n";
            String edited = draft.getContent().replace("原标题", "新标题更长").replace("\r\n", separator) + "更新";
            NoteContent saved = service.saveContent(USER, path, edited, draft.getHash());
            equal("rose", saved.getColor());
            equal(edited, saved.getContent());
            equal(raw.replace("原标题", "新标题更长").replace("\r\n", separator) + "更新", Files.readString(vault.resolve(path)));
        }

        // 同时改动属性两侧并删除别名来源时，保留磁盘颜色和注释，不能影响嵌套同名键。
        String path = "更换文件头.md";
        String raw = "---\nkey: &key betta-color\npalette: &chosen rose\n*key: *chosen # 分类\ntitle: 旧\n---\n正文";
        service.create(USER, path, "file", raw);
        String edited = "---\ntitle: 新\nmeta: {betta-color: teal}\n---\n正文";
        NoteContent saved = service.saveContent(USER, path, edited, service.readContent(USER, path).getHash());
        equal(edited, saved.getContent());
        equal(edited.replace("title:", "betta-color: rose # 分类\ntitle:"), Files.readString(vault.resolve(path)));

        String explicit = edited.replace("title:", "betta-color: 'sage' # 手动录入\ntitle:");
        service.saveContent(USER, path, explicit, saved.getHash());
        equal(explicit.replace("'sage'", "'rose'"), Files.readString(vault.resolve(path)));
    }

    private static void importedUnknownColorKeepsOpenDraft(Path vault) throws Exception
    {
        NoteFileServiceImpl service = new NoteFileServiceImpl();
        String path = "旧笔记.md";
        String imported = "---\nbetta-color: 'unknown' # 外部导入\ntitle: 旧笔记\n---\n正文";
        service.create(USER, path, "file", imported);
        NoteContent before = service.readContent(USER, path);
        equal("slate", before.getColor());
        equal(imported, before.getContent());
        service.updateColor(USER, path, "amber");
        equal(before.getHash(), service.readContent(USER, path).getHash());
        service.saveContent(USER, path, before.getContent() + "增加", before.getHash());
        equal(imported.replace("'unknown'", "'amber'") + "增加", Files.readString(vault.resolve(path)));
    }

    private static void preservesMarkdownAndYaml()
    {
        String[] examples = {
                "", "\uFEFF段落\r\n正文", "---\n分隔线之间的正文\n---\n结束", "---\n---\n末尾",
                "---\nx: y\nnested:\n  betta-color: rose\n---\n正文",
                "---\n{title: 一篇, tags: [a, b]}\n---\n正文"
        };
        for (String example : examples)
        {
            String raw = NoteColorMetadata.parse(example).withColor("sage");
            NoteColorMetadata colored = NoteColorMetadata.parse(raw);
            equal("sage", colored.color());
            equal(example, colored.editableContent());
            equal(example + "\n更新", NoteColorMetadata.parse(colored.withEditableContent(example + "\n更新")).editableContent());
        }
        String imported = "\uFEFF---\r\ntitle: 表情 🐳\r\n'betta-color': \"rose\" # 色签\r\n"
                + "desc: |\r\n  betta-color: 仅是文字\r\n---\r\n正文\r\n";
        NoteColorMetadata metadata = NoteColorMetadata.parse(imported);
        equal("rose", metadata.color());
        equal(imported.replace("\"rose\"", "\"amber\""), metadata.withColor("amber"));
        equal(imported + "更新", metadata.withEditableContent(metadata.editableContent() + "更新"));
        String alias = "---\nother: &chosen rose\nbetta-color: *chosen\n---\n";
        equal(alias.replace("*chosen", "teal"), NoteColorMetadata.parse(alias).withColor("teal"));
        String aliasKey = "---\nkey: &alias betta-color\n*alias: sage\n---\n内容";
        equal(aliasKey.replace("*alias: sage", "*alias: rose"), NoteColorMetadata.parse(aliasKey).withColor("rose"));
        equal("sage", NoteColorMetadata.parse(NoteColorMetadata.parse("---\nbetta-color:\n---\n正文").withColor("sage")).color());
    }

    private static void importedBlockColorsKeepSiblingFields(Path vault) throws Exception
    {
        NoteFileServiceImpl service = new NoteFileServiceImpl();
        String[][] cases = {
                {"  ", "    theme: busy", "    teal"},
                {"  ", "    - mint\r\n    - [one, two]", "    teal"},
                {"  ", "    theme:\r\n      - |\r\n        busy", "    teal"},
                {"", "- mint\r\n- rose", "  teal"}
        };
        for (int index = 0; index < cases.length; index++)
        {
            String indent = cases[index][0];
            String prefix = "\uFEFF---\r\n" + indent + "betta-color:\r\n";
            String comment = index == 0 ? "" : indent + "# 同级属性的注释\r\n";
            String tail = "\r\n" + comment + indent + "title: 旅行\r\n---\r\n正文";
            String imported = prefix + cases[index][1] + tail;
            String expected = prefix + cases[index][2] + tail;
            String path = "块属性" + index + ".md";
            service.create(USER, path, "file", imported);
            NoteContent draft = service.readContent(USER, path);
            service.updateColor(USER, path, "teal");
            equal(expected, Files.readString(vault.resolve(path)));
            NoteContent reread = service.readContent(USER, path);
            equal("teal", reread.getColor());
            equal(draft.getHash(), reread.getHash());
            service.saveContent(USER, path, draft.getContent() + "更新", draft.getHash());
            equal(expected + "更新", Files.readString(vault.resolve(path)));
        }
        // 删除颜色块会使同级属性的别名失去定义时，请求必须在写入前失败，保留原文件。
        String path = "有依赖的颜色块.md";
        String linked = "---\nbetta-color:\n  item: &source busy\nother: *source\n---\n笔记";
        service.create(USER, path, "file", linked);
        expectRejected(() -> service.updateColor(USER, path, "slate"));
        equal(linked, Files.readString(vault.resolve(path)));
    }

    private static void protectsAnchorsAndTypedValues(Path vault) throws Exception
    {
        NoteFileServiceImpl service = new NoteFileServiceImpl();
        String[] protectedProperties = {
                "betta-color: &palette\n  theme: busy\ndetails: *palette",
                "earlier: &p earlier\nbetta-color:\n  field: &p later\ndetails: *p",
                "betta-color: &palette 'rose'\ndetails: *palette",
                "betta-color: !!map\n  theme: busy\ndetails: 旅行",
                "betta-color: !!seq [1, 2]\ndetails: 旅行",
                "betta-color: !!int 7\ndetails: 旅行"
        };
        for (int index = 0; index < protectedProperties.length; index++)
        {
            String path = "导入属性" + index + ".md";
            String raw = "---\n" + protectedProperties[index] + "\n---\n正文";
            service.create(USER, path, "file", raw);
            NoteContent draft = service.readContent(USER, path);
            equal(raw, draft.getContent());
            expectRejected(() -> service.updateColor(USER, path, "teal"));
            equal(raw, Files.readString(vault.resolve(path)));
            if ("rose".equals(draft.getColor()))
            {
                FileTime originalTime = Files.getLastModifiedTime(vault.resolve(path));
                equal("rose", service.updateColor(USER, path, "rose").getColor());
                equal(originalTime, Files.getLastModifiedTime(vault.resolve(path)));
            }
            service.saveContent(USER, path, draft.getContent() + "更新", draft.getHash());
            equal(raw + "更新", Files.readString(vault.resolve(path)));
        }

        String path = "可换色属性.md";
        String[] supported = {"betta-color: !!str \"sage\"\ntitle: 旅行",
                "palette: &reference sage\nbetta-color: *reference\ndetails: *reference"};
        for (String properties : supported)
        {
            String raw = "---\n" + properties + "\n---\n正文";
            Files.writeString(vault.resolve(path), raw);
            NoteContent draft = service.readContent(USER, path);
            equal("sage", draft.getColor());
            equal("teal", service.updateColor(USER, path, "teal").getColor());
            String expected = raw.replace("\"sage\"", "\"teal\"").replace("betta-color: *reference", "betta-color: teal");
            equal(expected, Files.readString(vault.resolve(path)));
            service.saveContent(USER, path, draft.getContent() + "更新", draft.getHash());
            equal(expected + "更新", Files.readString(vault.resolve(path)));
        }
    }

    private static void favoriteReadFailureKeepsEntry(Path vault) throws Exception
    {
        NoteFileServiceImpl service = new NoteFileServiceImpl();
        String path = "暂不可读.md";
        Files.write(vault.resolve(path), new byte[] {(byte) 0xc3});
        service.favorite(USER, path, true);
        String entries = Files.readString(vault.resolve(".favorites"));
        check(service.favorites(USER).stream().anyMatch(node -> path.equals(node.getPath())));
        equal(entries, Files.readString(vault.resolve(".favorites")));
        Files.writeString(vault.resolve(path), "已修复");
        service.updateColor(USER, path, "teal");
        check(service.favorites(USER).stream().anyMatch(node -> path.equals(node.getPath()) && "teal".equals(node.getColor())));
    }

    private static void expectRejected(Runnable action)
    {
        try
        {
            action.run();
            throw new AssertionError("此操作应被拒绝");
        }
        catch (ServiceException expected)
        {
            // 正式接口的业务失败需保留先前的笔记内容和颜色。
        }
    }

    private static void equal(Object expected, Object actual)
    {
        if (!Objects.equals(expected, actual))
        {
            throw new AssertionError("预期 <" + expected + ">，实际 <" + actual + ">");
        }
    }

    private static void check(boolean condition)
    {
        if (!condition)
        {
            throw new AssertionError("笔记颜色回归断言失败");
        }
    }
}
