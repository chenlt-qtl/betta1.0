package com.betta.system.domain.note;

import java.util.ArrayList;
import java.util.List;
import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * Obsidian compatible note tree node.
 */
public class NoteTreeNode
{
    private String name;

    private String path;

    private String type;

    /** 收藏列表和选色响应携带笔记颜色，普通文件树不读取正文。 */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private String color;

    private Long size;

    private Long updateTime;

    private List<NoteTreeNode> children = new ArrayList<>();

    public String getName()
    {
        return name;
    }

    public void setName(String name)
    {
        this.name = name;
    }

    public String getPath()
    {
        return path;
    }

    public void setPath(String path)
    {
        this.path = path;
    }

    public String getType()
    {
        return type;
    }

    public void setType(String type)
    {
        this.type = type;
    }

    public String getColor()
    {
        return color;
    }

    public void setColor(String color)
    {
        this.color = color;
    }

    public Long getSize()
    {
        return size;
    }

    public void setSize(Long size)
    {
        this.size = size;
    }

    public Long getUpdateTime()
    {
        return updateTime;
    }

    public void setUpdateTime(Long updateTime)
    {
        this.updateTime = updateTime;
    }

    public List<NoteTreeNode> getChildren()
    {
        return children;
    }

    public void setChildren(List<NoteTreeNode> children)
    {
        this.children = children;
    }
}
