package io.dsh.pet;

/** 仅命令模式的轻量意图判断：把明确的任务/控制语句交给 DSH，普通闲聊留给 App 模型。 */
public final class DshCommand {
    private DshCommand() {}

    private static final String[] VERBS = {
            "打开", "关闭", "运行", "执行", "启动", "停止", "安装", "卸载",
            "下载", "上传", "搜索", "查询", "查一下", "查看", "读取", "写入",
            "修改", "编辑", "删除", "创建", "新建", "移动", "复制", "重命名",
            "构建", "编译", "部署", "测试", "修复", "检查", "整理", "生成",
            "导出", "导入", "设置", "发送", "提醒", "定时", "任务", "命令",
            "代码", "文件", "目录", "项目", "终端", "脚本", "控制", "执行一下",
            "帮我做", "帮我改", "帮我看", "帮我把", "帮我查", "给我做",
            "给我改", "给我查", "跑一下", "跑个", "改一下", "查一下"
    };

    public static boolean isCommand(String text) {
        if (text == null) return false;
        String t = text.trim();
        if (t.length() < 2) return false;
        for (String v : VERBS) if (t.contains(v)) return true;
        // 明确的祈使句
        return t.startsWith("请") || t.startsWith("帮我") || t.startsWith("给我")
                || t.startsWith("麻烦") || t.startsWith("把");
    }
}
