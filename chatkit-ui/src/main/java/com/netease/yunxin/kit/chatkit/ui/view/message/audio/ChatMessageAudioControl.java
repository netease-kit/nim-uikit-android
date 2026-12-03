// Copyright (c) 2022 NetEase, Inc. All rights reserved.
// Use of this source code is governed by a MIT license that can be
// found in the LICENSE file.

package com.netease.yunxin.kit.chatkit.ui.view.message.audio;

import android.media.MediaPlayer;
import android.os.SystemClock;
import android.text.TextUtils;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import com.netease.nimlib.sdk.media.player.OnPlayListener;
import com.netease.nimlib.sdk.v2.message.attachment.V2NIMMessageAudioAttachment;
import com.netease.nimlib.sdk.v2.message.enums.V2NIMMessageType;
import com.netease.yunxin.kit.alog.ALog;
import com.netease.yunxin.kit.chatkit.model.IMMessageInfo;
import com.netease.yunxin.kit.chatkit.repo.ChatRepo;
import com.netease.yunxin.kit.chatkit.ui.R;
import com.netease.yunxin.kit.chatkit.ui.common.MessageHelper;
import com.netease.yunxin.kit.chatkit.ui.model.ChatMessageBean;
import com.netease.yunxin.kit.chatkit.ui.view.message.adapter.ChatMessageAdapter;
import com.netease.yunxin.kit.chatkit.utils.MessageExtensionHelper;
import com.netease.yunxin.kit.common.ui.utils.ToastX;
import com.netease.yunxin.kit.common.utils.FileUtils;
import com.netease.yunxin.kit.common.utils.storage.StorageUtil;
import com.netease.yunxin.kit.corekit.im2.audioplayer.BaseAudioControl;
import com.netease.yunxin.kit.corekit.im2.audioplayer.Playable;
import com.netease.yunxin.kit.corekit.im2.extend.ProgressFetchCallback;
import com.netease.yunxin.kit.corekit.im2.provider.V2MessageProvider;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.json.JSONObject;

public class ChatMessageAudioControl extends BaseAudioControl<IMMessageInfo> {
  private static ChatMessageAudioControl mChatMessageAudioControl = null;

  private static final String READ_KEY = "audioMessageHaveRead";

  private static final String TAG = "ChatMessageAudioControl";
  private static final String LIB_TAG = "ChatKit-UI";

  private boolean mIsNeedPlayNext = false;

  private ChatMessageAdapter mAdapter;

  private IMMessageInfo mItem = null;

  private boolean mShouldStop = false;

  /** 进页预取的语音条数（只从已拉取的消息里挑，不额外发起消息查询） */
  private static final int PREFETCH_AUDIO_COUNT = 5;

  /** 正在下载中的语音（messageClientId → 开始时间），避免重复点击/重复预取发起多次下载 */
  private final Map<String, Long> downloadingAudio = new HashMap<>();

  /** 下载标记的有效期：超过该时长视为回调丢失，允许重新发起，避免语音永久点不动 */
  private static final long DOWNLOAD_FLAG_TIMEOUT_MS = 30_000L;

  private boolean isAudioDownloading(String messageId) {
    Long startAt = downloadingAudio.get(messageId);
    if (startAt == null) {
      return false;
    }
    if (SystemClock.elapsedRealtime() - startAt > DOWNLOAD_FLAG_TIMEOUT_MS) {
      downloadingAudio.remove(messageId);
      ALog.w(LIB_TAG, TAG, "download flag timeout, reset:" + messageId);
      return false;
    }
    return true;
  }

  /** 用户点击后等待下载完成再播放的请求（预取下载中再次点击时也不会被吞掉） */
  private PendingPlay pendingPlay;

  private static final class PendingPlay {
    final IMMessageInfo message;
    final AudioControlListener listener;
    final int streamType;
    final long delayMillis;

    PendingPlay(
        IMMessageInfo message, AudioControlListener listener, int streamType, long delayMillis) {
      this.message = message;
      this.listener = listener;
      this.streamType = streamType;
      this.delayMillis = delayMillis;
    }

    boolean matches(String messageId) {
      return message != null
          && message.getMessage() != null
          && TextUtils.equals(message.getMessage().getMessageClientId(), messageId);
    }
  }

  private ChatMessageAudioControl() {
    super(true);
  }

  public static ChatMessageAudioControl getInstance() {
    if (mChatMessageAudioControl == null) {
      synchronized (ChatMessageAudioControl.class) {
        if (mChatMessageAudioControl == null) {
          mChatMessageAudioControl = new ChatMessageAudioControl();
        }
      }
    }

    return mChatMessageAudioControl;
  }

  @Override
  protected void setOnPlayListener(
      Playable playingPlayable, AudioControlListener audioControlListener) {
    this.audioControlListener = audioControlListener;

    BasePlayerListener basePlayerListener =
        new BasePlayerListener(currentAudioPlayer, playingPlayable) {

          @Override
          public void onInterrupt() {
            if (!checkAudioPlayerValid()) {
              return;
            }

            super.onInterrupt();
            cancelPlayNext();
          }

          @Override
          public void onError(String error) {
            if (!checkAudioPlayerValid()) {
              return;
            }

            super.onError(error);
            cancelPlayNext();
          }

          @Override
          public void onPrepared() {
            super.onPrepared();
            if (!checkAudioPlayerValid()) {
              return;
            }
            if (listenerPlayingPlayable instanceof ChatMessageAudioPlayable) {
              IMMessageInfo playing =
                  ((ChatMessageAudioPlayable) listenerPlayingPlayable).getMessage();
              if (playing != null && isUnreadAudioMessage(playing)) {
                setAudioMessageHaveRead(playing);
              }
            }
          }

          @Override
          public void onCompletion() {
            if (!checkAudioPlayerValid()) {
              return;
            }

            resetAudioController(listenerPlayingPlayable);

            boolean isLoop = false;
            if (mIsNeedPlayNext) {
              if (mAdapter != null && mItem != null) {
                isLoop = playNextAudio(mAdapter, mItem);
              }
            }

            if (!isLoop) {
              if (audioControlListener != null) {
                audioControlListener.onEndPlay(currentPlayable);
              }

              playSuffix();
            }
          }
        };

    basePlayerListener.setAudioControlListener(audioControlListener);
    currentAudioPlayer.setOnPlayListener(basePlayerListener);
  }

  @SuppressWarnings("unchecked")
  public void setAudioControlListenerWhenPlaying(AudioControlListener audioControlListener) {
    if (!isPlayingAudio()) {
      return;
    }
    OnPlayListener playListener = currentAudioPlayer.getOnPlayListener();
    if (playListener instanceof BaseAudioControl<?>.BasePlayerListener) {
      ((BasePlayerListener) playListener).setAudioControlListener(audioControlListener);
    }
  }

  @Override
  public IMMessageInfo getPlayingAudio() {
    if (isPlayingAudio() && currentPlayable instanceof ChatMessageAudioPlayable) {
      return ((ChatMessageAudioPlayable) currentPlayable).getMessage();
    } else {
      return null;
    }
  }

  @Override
  public void startPlayAudioDelay(
      final long delayMillis,
      final IMMessageInfo message,
      final AudioControlListener audioControlListener,
      final int audioStreamType) {
    // if not exit need download
    V2NIMMessageAudioAttachment audioAttachment =
        (V2NIMMessageAudioAttachment) message.getMessage().getAttachment();
    if (audioAttachment == null) {
      return;
    }
    mShouldStop = false;
    String messageId = message.getMessage().getMessageClientId();
    String path = MessageHelper.getMessageAttachPath(message.getMessage());
    if (TextUtils.isEmpty(path)) {
      ALog.w(LIB_TAG, TAG, "startPlayAudioDelay, empty path, messageId:" + messageId);
      return;
    }
    if (FileUtils.isFileExists(path)) {
      pendingPlay = null;
      startPlayAudio(message, audioControlListener, audioStreamType, true, delayMillis, path);
      return;
    }
    // 挂起本次播放请求：若预取或上一次点击已在下载，则由下载回调补播，避免"点了没反应"
    pendingPlay = new PendingPlay(message, audioControlListener, audioStreamType, delayMillis);
    if (isAudioDownloading(messageId)) {
      ALog.d(LIB_TAG, TAG, "startPlayAudioDelay, downloading, wait for done:" + messageId);
      return;
    }
    downloadingAudio.put(messageId, SystemClock.elapsedRealtime());
    downloadAndPlay(message, path);
  }

  /** 下载完成后播放挂起的请求；失败则提示并复位，避免"静默失败 + 稍后突然出声" */
  private void downloadAndPlay(IMMessageInfo message, String path) {
    String messageId = message.getMessage().getMessageClientId();
    ChatRepo.downloadAttachment(
        message.getMessage(),
        path,
        new ProgressFetchCallback<String>() {
          @Override
          public void onError(int errorCode, @NonNull String errorMsg) {
            downloadingAudio.remove(messageId);
            if (mShouldStop || pendingPlay == null || !pendingPlay.matches(messageId)) {
              return;
            }
            pendingPlay = null;
            ALog.w(LIB_TAG, TAG, "download audio failed, code:" + errorCode + " msg:" + errorMsg);
            ToastX.showShortToast(R.string.chat_audio_download_failed);
          }

          @Override
          public void onSuccess(@Nullable String data) {
            downloadingAudio.remove(messageId);
            playPendingIfMatched(messageId, data);
          }

          @Override
          public void onProgress(int progress) {}
        });
  }

  /** 下载完成（含预取下载）后，若有对应的挂起播放请求则补播 */
  private void playPendingIfMatched(String messageId, String filePath) {
    PendingPlay request = pendingPlay;
    if (request == null || !request.matches(messageId)) {
      return;
    }
    pendingPlay = null;
    if (mShouldStop) {
      ALog.d(LIB_TAG, TAG, "download done but page stopped, messageId:" + messageId);
      return;
    }
    startPlayAudio(
        request.message, request.listener, request.streamType, true, request.delayMillis, filePath);
  }

  /**
   * 预取最近若干条语音消息（只下载不播放）。
   *
   * <p>只从调用方已持有的消息列表中挑选，不会额外发起消息查询。
   *
   * @param messages 已加载的消息列表
   * @param maxCount 最多预取条数
   */
  public void prefetchAudio(List<ChatMessageBean> messages, int maxCount) {
    if (messages == null || messages.isEmpty() || maxCount <= 0) {
      return;
    }
    int count = 0;
    for (int i = messages.size() - 1; i >= 0 && count < maxCount; i--) {
      ChatMessageBean bean = messages.get(i);
      if (bean == null || bean.getMessageData() == null) {
        continue;
      }
      IMMessageInfo message = bean.getMessageData();
      if (message.getMessage() == null
          || message.getMessage().getMessageType() != V2NIMMessageType.V2NIM_MESSAGE_TYPE_AUDIO) {
        continue;
      }
      String path = MessageHelper.getMessageAttachPath(message.getMessage());
      if (TextUtils.isEmpty(path) || FileUtils.isFileExists(path)) {
        continue;
      }
      String messageId = message.getMessage().getMessageClientId();
      if (isAudioDownloading(messageId)) {
        continue;
      }
      downloadingAudio.put(messageId, SystemClock.elapsedRealtime());
      ChatRepo.downloadAttachment(
          message.getMessage(),
          path,
          new ProgressFetchCallback<String>() {
            @Override
            public void onError(int errorCode, @NonNull String errorMsg) {
              downloadingAudio.remove(messageId);
            }

            @Override
            public void onSuccess(@Nullable String data) {
              downloadingAudio.remove(messageId);
              // 若用户此刻正等待这条语音播放，下载完成即补播
              playPendingIfMatched(messageId, data);
            }

            @Override
            public void onProgress(int progress) {}
          });
      count++;
    }
  }

  //need not resetOrigAudioStreamType while play audio one by one
  private void startPlayAudio(
      IMMessageInfo message,
      AudioControlListener audioControlListener,
      int audioStreamType,
      boolean resetOrigAudioStreamType,
      long delayMillis,
      String filePath) {
    if (StorageUtil.isExternalStorageExist()) {
      if (startAudio(
          new ChatMessageAudioPlayable(message, filePath),
          audioControlListener,
          audioStreamType,
          resetOrigAudioStreamType,
          delayMillis)) {
        // 已读改为在真正开始播放时标记（见 setOnPlayListener.onPrepared）
      }
    } else {
      //todo show toast sdcard not exist
    }
  }

  private boolean playNextAudio(ChatMessageAdapter tAdapter, IMMessageInfo messageItem) {
    final List<ChatMessageBean> list = tAdapter.getMessageList();
    int index = 0;
    int nextIndex = -1;
    //find the one is playing
    for (int i = 0; i < list.size(); ++i) {
      IMMessageInfo item = list.get(i).getMessageData();
      if (item.equals(messageItem)) {
        index = i;
        break;
      }
    }
    //find next
    for (int i = index; i < list.size(); ++i) {
      IMMessageInfo message = list.get(i).getMessageData();
      if (isUnreadAudioMessage(message)) {
        nextIndex = i;
        break;
      }
    }

    if (nextIndex == -1) {
      cancelPlayNext();
      return false;
    }
    IMMessageInfo message = list.get(nextIndex).getMessageData();
    V2NIMMessageAudioAttachment attach =
        (V2NIMMessageAudioAttachment) message.getMessage().getAttachment();
    if (mChatMessageAudioControl != null && attach != null) {
      // 判断附件是否存在，如果没又则直接返回
      if (attach.getPath() == null || !FileUtils.isFileExists(attach.getPath())) {
        cancelPlayNext();
        return false;
      }
      //       更新消息已读状态，V2 可能需要放到localExtension 实现
      if (!isUnreadAudioMessage(message)) {
        setAudioMessageHaveRead(message);
      }
      //continuous play 1.go on playingAudioStreamType 2.stop
      //  resetOrigAudioStreamType
      mChatMessageAudioControl.startPlayAudio(
          message, null, getCurrentAudioStreamType(), false, 0, null);
      mItem = list.get(nextIndex).getMessageData();
      tAdapter.notifyItemChanged(index);
      return true;
    }
    return false;
  }

  private void cancelPlayNext() {
    setPlayNext(false, null, null);
  }

  public void setPlayNext(boolean isPlayNext, ChatMessageAdapter adapter, IMMessageInfo item) {
    mIsNeedPlayNext = isPlayNext;
    mAdapter = adapter;
    mItem = item;
  }

  @Override
  protected MediaPlayer getSuffixPlayer() {
    //todo if you need suffix play,set here
    return null;
  }

  public void stopAudio() {
    mShouldStop = true;
    pendingPlay = null;
    super.stopAudio();
  }

  public boolean isUnreadAudioMessage(IMMessageInfo message) {
    if (message.getMessage().getMessageType() != V2NIMMessageType.V2NIM_MESSAGE_TYPE_AUDIO
        || message.getMessage().isSelf()) {
      return false;
    }
    Map<String, Object> localExtensionMap =
        MessageExtensionHelper.parseJsonStringToMap(message.getMessage().getLocalExtension());
    if (localExtensionMap != null) {
      Object object = localExtensionMap.get(READ_KEY);
      if (object instanceof Boolean) {
        return !((Boolean) object);
      }
    }
    return false;
  }

  public void setAudioMessageHaveRead(IMMessageInfo message) {
    if (message.getMessage().getMessageType() != V2NIMMessageType.V2NIM_MESSAGE_TYPE_AUDIO
        || message.getMessage().isSelf()) {
      return;
    }
    Map<String, Object> localExtensionMap =
        MessageExtensionHelper.parseJsonStringToMap(message.getMessage().getLocalExtension());
    if (localExtensionMap == null) {
      localExtensionMap = new HashMap<>();
    }
    localExtensionMap.put(READ_KEY, true);
    V2MessageProvider.updateMessageLocalExtension(
        message.getMessage(), (new JSONObject(localExtensionMap)).toString(), null);
  }
}
