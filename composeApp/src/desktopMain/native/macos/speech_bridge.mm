#import <AVFoundation/AVFoundation.h>
#import <Speech/Speech.h>
#include <jni.h>
#include <vector>

namespace {
NSString *fromJava(JNIEnv *env, jstring str) {
    const jchar *chars = env->GetStringChars(str, nullptr);
    if (!chars) return nil;
    NSString *value = [[NSString alloc] initWithCharacters:chars length:env->GetStringLength(str)];
    env->ReleaseStringChars(str, chars);
    return value;
}

jstring toJava(JNIEnv *env, NSString *str) {
    std::vector<jchar> chars(str.length);
    if (!chars.empty()) [str getCharacters:chars.data() range:NSMakeRange(0, str.length)];
    return env->NewString(chars.data(), static_cast<jsize>(chars.size()));
}

bool hasUsageDescriptions() {
    NSBundle *bundle = NSBundle.mainBundle;
    return [[bundle objectForInfoDictionaryKey:@"NSMicrophoneUsageDescription"] length] > 0 &&
           [[bundle objectForInfoDictionaryKey:@"NSSpeechRecognitionUsageDescription"] length] > 0;
}
}

@interface NuvioSpeechSession : NSObject
@property(nonatomic, copy) NSString *tag;
@property(nonatomic, copy) NSString *status;
@property(nonatomic, copy) NSString *transcript;
@property(nonatomic, strong) SFSpeechRecognizer *recognizer;
@property(nonatomic, strong) SFSpeechAudioBufferRecognitionRequest *request;
@property(nonatomic, strong) SFSpeechRecognitionTask *task;
@property(nonatomic, strong) AVAudioEngine *engine;
@property(nonatomic, strong) NSTimer *silenceTimer;
@property(nonatomic) BOOL tapInstalled;
@property(nonatomic) BOOL ending;
- (void)begin;
- (void)finish:(NSString *)status;
@end

@implementation NuvioSpeechSession
- (BOOL)isListening {
    @synchronized (self) { return [self.status isEqualToString:@"listening"]; }
}

// AVAudioEngine and recognizer lifecycle stay on the AppKit main queue. Only the
// immutable status and transcript snapshots are shared with the JVM's UI thread.
- (void)closeInput {
    if (self.tapInstalled) {
        [self.engine stop];
        [self.engine.inputNode removeTapOnBus:0];
        self.tapInstalled = NO;
    }
    [self.request endAudio];
    self.engine = nil;
}

- (void)finish:(NSString *)status {
    @synchronized (self) { self.status = status; }
    [self.silenceTimer invalidate];
    self.silenceTimer = nil;
    [self closeInput];
    [self.task cancel];
    self.task = nil;
    self.request = nil;
    self.recognizer = nil;
}

- (void)scheduleSilence:(NSTimeInterval)seconds {
    [self.silenceTimer invalidate];
    __weak NuvioSpeechSession *weakSelf = self;
    self.silenceTimer = [NSTimer scheduledTimerWithTimeInterval:seconds repeats:NO block:^(NSTimer *) {
        NuvioSpeechSession *session = weakSelf;
        if (![session isListening]) return;
        if (session.ending || session.transcript.length == 0) {
            [session finish:session.transcript.length > 0 ? @"done" : @"failed"];
            return;
        }
        session.ending = YES;
        [session closeInput];
        [session scheduleSilence:1.5]; // Give Speech time to deliver its final hypothesis.
    }];
    [[NSRunLoop mainRunLoop] addTimer:self.silenceTimer forMode:NSRunLoopCommonModes];
}

- (void)listen {
    if (![self isListening]) return;
    if (!self.recognizer.available) { [self finish:@"unavailable"]; return; }
    @try {
        self.engine = [[AVAudioEngine alloc] init];
        AVAudioInputNode *input = self.engine.inputNode;
        AVAudioFormat *format = [input outputFormatForBus:0];
        if (format.sampleRate <= 0 || format.channelCount == 0) { [self finish:@"no_mic"]; return; }
        SFSpeechAudioBufferRecognitionRequest *request = [[SFSpeechAudioBufferRecognitionRequest alloc] init];
        request.shouldReportPartialResults = YES;
        request.taskHint = SFSpeechRecognitionTaskHintDictation;
        self.request = request;
        [input installTapOnBus:0 bufferSize:1024 format:format block:^(AVAudioPCMBuffer *buffer, AVAudioTime *) {
            [request appendAudioPCMBuffer:buffer];
        }];
        self.tapInstalled = YES;
        NSError *startError = nil;
        if (![self.engine startAndReturnError:&startError]) { [self finish:@"no_mic"]; return; }

        __weak NuvioSpeechSession *weakSelf = self;
        self.task = [self.recognizer recognitionTaskWithRequest:request resultHandler:^(SFSpeechRecognitionResult *result, NSError *error) {
            dispatch_async(dispatch_get_main_queue(), ^{
                NuvioSpeechSession *session = weakSelf;
                if (![session isListening]) return;
                NSString *text = result.bestTranscription.formattedString;
                if (text.length && ![text isEqualToString:session.transcript]) {
                    @synchronized (session) { session.transcript = text; }
                    if (!session.ending) [session scheduleSilence:2.5];
                }
                if (result.isFinal || error) {
                    [session finish:session.transcript.length ? @"done" : @"failed"];
                }
            });
        }];
        [self scheduleSilence:7.0];
    } @catch (NSException *) {
        [self finish:@"no_mic"];
    }
}

- (void)requestMicrophone {
    if (![self isListening]) return;
    AVAuthorizationStatus status = [AVCaptureDevice authorizationStatusForMediaType:AVMediaTypeAudio];
    if (status == AVAuthorizationStatusAuthorized) { [self listen]; return; }
    if (status != AVAuthorizationStatusNotDetermined) { [self finish:@"mic_permission"]; return; }
    [AVCaptureDevice requestAccessForMediaType:AVMediaTypeAudio completionHandler:^(BOOL granted) {
        dispatch_async(dispatch_get_main_queue(), ^{
            if (![self isListening]) return;
            if (granted) [self listen]; else [self finish:@"mic_permission"];
        });
    }];
}

- (void)begin {
    if (![self isListening]) return;
    // TCC kills a process that requests these services without usage descriptions.
    if (!hasUsageDescriptions()) { [self finish:@"unavailable"]; return; }
    self.recognizer = self.tag.length ? [[SFSpeechRecognizer alloc] initWithLocale:[NSLocale localeWithLocaleIdentifier:self.tag]]
                                      : [[SFSpeechRecognizer alloc] init];
    if (!self.recognizer) { [self finish:@"language"]; return; }
    SFSpeechRecognizerAuthorizationStatus status = SFSpeechRecognizer.authorizationStatus;
    if (status == SFSpeechRecognizerAuthorizationStatusAuthorized) { [self requestMicrophone]; return; }
    if (status != SFSpeechRecognizerAuthorizationStatusNotDetermined) { [self finish:@"speech_permission"]; return; }
    [SFSpeechRecognizer requestAuthorization:^(SFSpeechRecognizerAuthorizationStatus permission) {
        dispatch_async(dispatch_get_main_queue(), ^{
            if (![self isListening]) return;
            if (permission == SFSpeechRecognizerAuthorizationStatusAuthorized) [self requestMicrophone];
            else [self finish:@"speech_permission"];
        });
    }];
}
@end

namespace {
// All JNI session access is on Compose's UI thread; native callbacks retain only their own session.
NuvioSpeechSession *current;
void stopCurrent() {
    NuvioSpeechSession *previous = current;
    current = nil;
    if (previous) {
        @synchronized (previous) { previous.status = @"done"; }
        dispatch_async(dispatch_get_main_queue(), ^{ [previous finish:@"done"]; });
    }
}
}

extern "C" JNIEXPORT jobjectArray JNICALL
Java_com_nuvio_app_features_search_NativeVoiceSearch_supportedLocales(JNIEnv *env, jobject) {
    @autoreleasepool {
        if (!hasUsageDescriptions()) return nullptr;
        auto locales = SFSpeechRecognizer.supportedLocales;
        auto result = env->NewObjectArray(static_cast<jsize>(locales.count), env->FindClass("java/lang/String"), nullptr);
        jsize index = 0;
        for (NSLocale *locale in locales) {
            auto tag = toJava(env, locale.localeIdentifier);
            env->SetObjectArrayElement(result, index++, tag);
            env->DeleteLocalRef(tag);
        }
        return result;
    }
}

extern "C" JNIEXPORT void JNICALL
Java_com_nuvio_app_features_search_NativeVoiceSearch_start(JNIEnv *env, jobject, jstring locale) {
    @autoreleasepool {
        stopCurrent();
        NuvioSpeechSession *session = [[NuvioSpeechSession alloc] init];
        session.tag = fromJava(env, locale);
        session.status = @"listening";
        session.transcript = @"";
        current = session;
        dispatch_async(dispatch_get_main_queue(), ^{ [session begin]; });
    }
}

extern "C" JNIEXPORT jobjectArray JNICALL
Java_com_nuvio_app_features_search_NativeVoiceSearch_poll(JNIEnv *env, jobject) {
    @autoreleasepool {
        NSString *status = @"done", *text = @"";
        NuvioSpeechSession *session = current;
        if (session) {
            @synchronized (session) { status = session.status; text = session.transcript; }
        }
        auto result = env->NewObjectArray(2, env->FindClass("java/lang/String"), nullptr);
        env->SetObjectArrayElement(result, 0, toJava(env, status));
        env->SetObjectArrayElement(result, 1, toJava(env, text));
        return result;
    }
}

extern "C" JNIEXPORT void JNICALL
Java_com_nuvio_app_features_search_NativeVoiceSearch_cancel(JNIEnv *, jobject) {
    @autoreleasepool { stopCurrent(); }
}
