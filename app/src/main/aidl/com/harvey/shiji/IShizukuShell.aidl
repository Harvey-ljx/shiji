package com.harvey.shiji;

interface IShizukuShell {
    /** 以 shell 身份执行一条命令，返回 "退出码|stdout|stderr"。 */
    String exec(String command);
}
