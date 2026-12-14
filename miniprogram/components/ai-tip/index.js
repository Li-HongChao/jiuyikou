/**
 * 场景提示插槽。
 *
 * 只做一件事：进页面拉一次提示语，拿到就显示，拿不到（50300/超时/空）就整块隐藏。
 * 任何异常都不上抛、不 toast —— 提示语不承载业务，不能抢主流程的注意力。
 */
const assistant = require('../../api/assistant')

Component({
  properties: {
    /** 场景 code：home / record / scan / body / trend / match / shopping / profile */
    scene: { type: String, value: 'home' }
  },

  data: {
    text: ''
  },

  lifetimes: {
    attached() {
      this.load()
    }
  },

  methods: {
    load() {
      const scene = this.data.scene
      assistant
        .prompts([scene])
        .then((data) => {
          const scenes = (data && data.scenes) || {}
          const text = scenes[scene]
          if (text) this.setData({ text })
        })
        .catch(() => {
          // 静默降级：插槽不显示即可
        })
    }
  }
})
