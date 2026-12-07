package com.batteryscope.app.engine;

import android.content.Context;

import com.batteryscope.app.data.Snap;

/**
 * 检测引擎接口（1.3）。
 *
 * <p>本应用内置两套实现：<b>自研引擎</b>（{@link SelfProvider}）与
 * <b>第三方引擎</b>（{@link ThirdPartyProvider}）。两者从数据来源、单位判定到滤波算法
 * 都是各自独立的实现，只共享一份原始采样，避免「同一套代码算两遍还叫互相验证」。</p>
 *
 * <p>接口故意做得很窄：喂一帧原始采样，吐一个 {@link Meter}。以后真接入外部商业 SDK，
 * 只要实现这个接口并注册到 {@link EngineHub}，双层校验和 UI 都不需要改。</p>
 */
public interface Provider {

    /** 引擎名（展示用） */
    String name();

    /** 一句话说明这套引擎的测量原理 */
    String principle();

    /** 这一帧是否可用（有的引擎需要累计窗口，刚启动时给不出数） */
    boolean ready();

    /** 用一帧原始采样算出本引擎的读数；返回 null 表示这一帧放弃 */
    Meter measure(Context c, Snap s);
}
