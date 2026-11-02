package com.xianji.app.sync

import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.time.LocalDate

/**
 * 在电脑上扮演一台家人的手机，用来和模拟器里的鲜记联调。平时跳过，设置环境变量才运行：
 * - XIANJI_HARNESS=host：电脑这边建家庭「测试之家」，邀请码 246810，模拟器手动输入地址 10.0.2.2 加入；
 * - XIANJI_HARNESS=join：电脑去加入模拟器的家庭，需要 XIANJI_TARGET（如 127.0.0.1:47392）和 XIANJI_CODE；
 * - XIANJI_HARNESS=knock：电脑「摇一摇」申请加入模拟器的家庭（模拟器要打开摇一摇），加入后 @ 主人发消息。
 * - XIANJI_HARNESS=likes：同 host，另外带一件妈妈吃完的东西，模拟器标成吃完的东西妈妈会自动点赞。
 * 结果写到 XIANJI_REPORT 指定的文件。
 */
class DesktopPeerHarness {
    private val mode = System.getenv("XIANJI_HARNESS")
    private val report = File(System.getenv("XIANJI_REPORT") ?: "build/harness-report.txt")

    @Test fun run() = runBlocking {
        assumeTrue(mode != null)
        val today = LocalDate.now().toEpochDay()
        when (mode) {
            "host" -> {
                val mom = FakePhone("妈妈").apply {
                    createFamily("测试之家")
                    addItem("妈妈买的酸奶", expiryEpochDay = today + 2)
                    addItem("妈妈买的面包", expiryEpochDay = today + 20)
                }
                mom.peer.startInvite("246810")
                // 只监听本机：模拟器通过 10.0.2.2 访问电脑的 127.0.0.1，不会触发防火墙弹窗
                val server = ServerSocket(FamilySync.DEFAULT_PORT, 50, InetAddress.getLoopbackAddress())
                mom.listen(server)
                log("host ready on ${server.localPort}, code 246810")
                val deadline = System.currentTimeMillis() + 8 * 60_000
                while (System.currentTimeMillis() < deadline && !File(report.path + ".stop").exists()) {
                    Thread.sleep(2_000)
                    dump(mom)
                }
                server.close()
            }
            "likes" -> {
                // 点赞联调：和 host 一样建「测试之家」（邀请码 246810），妈妈带一件她喝完的牛奶，模拟器里可以给她点赞；
                // 模拟器那边标成吃完的东西，妈妈过几秒自动点赞。模拟器发现不了电脑，设了 XIANJI_TARGET（adb forward 过的地址）
                // 时妈妈每轮主动连过去同步一次
                val mom = FakePhone("妈妈").apply {
                    createFamily("测试之家")
                    addItem("妈妈喝完的牛奶", expiryEpochDay = today + 2)
                    update("妈妈喝完的牛奶") { it.copy(status = "USED", handledBy = "妈妈", handledById = memberId, handledAt = System.currentTimeMillis()) }
                }
                mom.peer.startInvite("246810")
                val server = ServerSocket(FamilySync.DEFAULT_PORT, 50, InetAddress.getLoopbackAddress())
                mom.listen(server)
                log("likes host ready on ${server.localPort}, code 246810")
                val target = System.getenv("XIANJI_TARGET")?.split(":")?.let { (h, p) -> InetSocketAddress(h, p.toInt()) }
                val deadline = System.currentTimeMillis() + 10 * 60_000
                while (System.currentTimeMillis() < deadline && !File(report.path + ".stop").exists()) {
                    Thread.sleep(2_000)
                    for (item in mom.items.values.toList()) {
                        val byOther = item.status == "USED" && item.handledBy != null && item.handledById != mom.memberId
                        if (byOther && (item.uid to mom.memberId) !in mom.likes) {
                            mom.like(item.uid)
                            log("mom liked ${item.name}")
                        }
                    }
                    if (target != null) mom.peer.sync { connect(target) }
                    dump(mom)
                }
                server.close()
            }
            "knock" -> {
                // 摇一摇申请加入模拟器的家庭；加入后 @ 对方发消息，并持续同步 3 分钟，方便在模拟器里回复
                val (host, port) = System.getenv("XIANJI_TARGET").split(":")
                val address = InetSocketAddress(host, port.toInt())
                val kid = FakePhone("小雨")
                log("knocking")
                val result = kid.peer.knock({ connect(address) }, "小雨")
                log("knock result: $result")
                if (result is JoinResult.Joined) {
                    val owner = kid.members[result.peerId]?.name ?: "家人"
                    kid.say("@$owner 晚上回家吃饭吗？", result.peerId)
                    kid.say("我买了草莓，放冰箱了")
                    val deadline = System.currentTimeMillis() + 3 * 60_000
                    while (System.currentTimeMillis() < deadline && !File(report.path + ".stop").exists()) {
                        kid.peer.sync { connect(address) }
                        dump(kid)
                        Thread.sleep(4_000)
                    }
                }
            }
            "demo" -> {
                // 录演示视频用：小雨带着一张葡萄的照片摇一摇加入；等 XIANJI_CHAT_GO 文件出现后 @ 主人发消息，
                // 收到主人回复后再回一句。持续同步，直到出现 .stop 文件
                val (host, port) = System.getenv("XIANJI_TARGET").split(":")
                val address = InetSocketAddress(host, port.toInt())
                val chatGo = File(System.getenv("XIANJI_CHAT_GO"))
                val kid = FakePhone("小雨").apply {
                    addItem("阳光玫瑰葡萄", expiryEpochDay = today + 6, photo = "p_demo_grapes.jpg", bytes = File(System.getenv("XIANJI_PHOTO")).readBytes())
                }
                var result: JoinResult = JoinResult.NoInvite
                while (result !is JoinResult.Joined && !File(report.path + ".stop").exists()) {
                    result = kid.peer.knock({ connect(address) }, "小雨")
                    log("knock result: ${result::class.simpleName}")
                    if (result !is JoinResult.Joined) Thread.sleep(3_000)
                }
                val owner = (result as? JoinResult.Joined)?.peerId
                var asked = false
                var replied = false
                while (!File(report.path + ".stop").exists() && owner != null) {
                    // 删掉触发文件 = 重来一遍聊天（模拟器那边也会清空）
                    if (asked && !chatGo.exists()) {
                        kid.messages.clear()
                        asked = false
                        replied = false
                    }
                    if (!asked && chatGo.exists()) {
                        kid.say("@${kid.members[owner]?.name ?: "妈妈"} 我买了葡萄放冰箱了，记得吃", owner)
                        asked = true
                    }
                    kid.peer.sync { connect(address) }
                    if (asked && !replied && kid.messages.values.any { it.authorId == owner }) {
                        Thread.sleep(1_500)
                        kid.say("好嘞，晚上见！")
                        replied = true
                        kid.peer.sync { connect(address) }
                    }
                    dump(kid)
                    Thread.sleep(2_000)
                }
            }
            "join" -> {
                val (host, port) = System.getenv("XIANJI_TARGET").split(":")
                val kid = FakePhone("小雨").apply { addItem("小雨买的葡萄", expiryEpochDay = today + 5, photo = "p_harness_grape.jpg", bytes = ByteArray(2048) { it.toByte() }) }
                val result = kid.peer.join({ connect(InetSocketAddress(host, port.toInt())) }, System.getenv("XIANJI_CODE"), "小雨")
                log("join result: $result")
                dump(kid)
            }
        }
    }

    private fun log(line: String) = report.appendText(line + "\n")

    private fun dump(phone: FakePhone) {
        val text = buildString {
            appendLine("family=${phone.family?.name} members=${phone.members.values.map { it.name }}")
            appendLine("joinedEvents=${phone.joinedEvents}")
            phone.items.values.forEach { appendLine("item ${it.name} status=${it.status} deleted=${it.deleted} by=${it.addedBy} photo=${it.photo}") }
            appendLine("photos=${phone.photos.keys}")
            phone.messages.values.sortedBy { it.createdAt }.forEach { appendLine("msg ${it.authorName}: ${it.text} mentions=${it.mentions.size}") }
            appendLine("mentionedMe=${phone.mentionedMe}")
            phone.likes.values.forEach { appendLine("like ${it.memberName} -> ${phone.items[it.itemUid]?.name} liked=${it.liked}") }
            appendLine("likedMe=${phone.likedMe}")
        }
        File(report.path + ".state").writeText(text)
    }
}
