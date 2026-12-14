/**
 * 环境配置：改地址只改这里。
 *
 * HOST 取值规则：
 *   - 开发者工具：localhost 或局域网 IP 都行（同机）。
 *   - 真机预览：**必须用电脑局域网 IP**，localhost 在手机上指向手机自己，必然连不上。
 *   - 生产：换备案过的 https 域名。
 *
 * 当前 = 本机 WLAN 地址。换网络（换 WiFi / 路由器重新分配）后要重新查：
 *   ipconfig | findstr IPv4
 */
const HOST = 'http://192.168.1.3:8080'

module.exports = {
  HOST,
  BASE_URL: HOST + '/api/v1',

  /**
   * 开发模式快捷登录：勾选后登录页多一个「开发模式登录」入口，
   * 走后端 dev 通道（code=dev），跳过真实微信授权，方便切换测试账号。
   * 上线前必须改成 false。
   */
  ALLOW_DEV_LOGIN: true,

  /** dev 通道默认手机号（后端测试账号） */
  DEV_PHONE: '13800000001'
}
