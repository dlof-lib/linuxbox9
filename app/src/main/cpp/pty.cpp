#include <jni.h>
#include <pty.h>
#include <unistd.h>
#include <signal.h>
#include <sys/wait.h>
#include <cerrno>
#include <string>
#include <vector>

static std::vector<std::string> toVector(JNIEnv *env, jobjectArray a) {
    std::vector<std::string> v;
    for (jsize i = 0; i < env->GetArrayLength(a); i++) {
        auto s = (jstring) env->GetObjectArrayElement(a, i);
        const char *c = env->GetStringUTFChars(s, nullptr);
        v.emplace_back(c);
        env->ReleaseStringUTFChars(s, c);
        env->DeleteLocalRef(s);
    }
    return v;
}

static std::vector<char *> pointers(std::vector<std::string> &v) {
    std::vector<char *> p;
    for (auto &s : v) p.push_back(&s[0]);
    p.push_back(nullptr);
    return p;
}

extern "C" JNIEXPORT jintArray JNICALL
Java_com_example_linuxbox_Pty_start(JNIEnv *env, jclass, jstring cmd, jobjectArray jargv, jobjectArray jenv) {
    auto args = toVector(env, jargv);
    auto vars = toVector(env, jenv);
    auto argv = pointers(args);
    auto envp = pointers(vars);
    const char *c = env->GetStringUTFChars(cmd, nullptr);
    std::string path(c);
    env->ReleaseStringUTFChars(cmd, c);

    struct winsize ws = {40, 60, 0, 0};
    int fd = -1;
    pid_t pid = forkpty(&fd, nullptr, nullptr, &ws);
    if (pid < 0) return nullptr;
    if (pid == 0) {
        execve(path.c_str(), argv.data(), envp.data());
        const char msg[] = "execve failed\n";
        write(2, msg, sizeof(msg) - 1);
        _exit(127);
    }
    jint r[2] = {fd, pid};
    jintArray out = env->NewIntArray(2);
    env->SetIntArrayRegion(out, 0, 2, r);
    return out;
}

extern "C" JNIEXPORT jint JNICALL
Java_com_example_linuxbox_Pty_read(JNIEnv *env, jclass, jint fd, jbyteArray buf) {
    char tmp[4096];
    size_t len = env->GetArrayLength(buf);
    if (len > sizeof(tmp)) len = sizeof(tmp);
    ssize_t n;
    do { n = read(fd, tmp, len); } while (n < 0 && errno == EINTR);
    if (n > 0) env->SetByteArrayRegion(buf, 0, n, reinterpret_cast<jbyte *>(tmp));
    return (jint) n;
}

extern "C" JNIEXPORT jint JNICALL
Java_com_example_linuxbox_Pty_write(JNIEnv *env, jclass, jint fd, jbyteArray data) {
    jsize len = env->GetArrayLength(data);
    std::vector<jbyte> b(len);
    env->GetByteArrayRegion(data, 0, len, b.data());
    jsize done = 0;
    while (done < len) {
        ssize_t n = write(fd, b.data() + done, len - done);
        if (n < 0 && errno == EINTR) continue;
        if (n <= 0) break;
        done += n;
    }
    return done;
}

extern "C" JNIEXPORT void JNICALL
Java_com_example_linuxbox_Pty_close(JNIEnv *, jclass, jint fd, jint pid) {
    close(fd);
    kill(pid, SIGKILL);
    waitpid(pid, nullptr, 0);
}
