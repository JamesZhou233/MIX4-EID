#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <unistd.h>

int main(int argc, char **argv) {
    const char *apk = "/product/app/uimlpaservice/uimlpaservice.apk";
    char executable[4096];
    ssize_t length = readlink("/proc/self/exe", executable, sizeof(executable) - 1);
    if (argc != 3 || length < 0 || length == sizeof(executable) - 1) {
        fputs("Usage: eid_probe --inspect|--eid-accept-callback-risk 0|1\n", stderr);
        return 2;
    }
    executable[length] = '\0';
    char *slash = strrchr(executable, '/');
    if (!slash) return 2;
    *slash = '\0';
    char classpath[8192];
    int count = snprintf(classpath, sizeof(classpath), "%s/eid_probe.jar:%s", executable, apk);
    if (count < 0 || (size_t)count >= sizeof(classpath) || setenv("CLASSPATH", classpath, 1)) {
        perror("CLASSPATH");
        return 3;
    }
    execl("/system/bin/app_process64", "app_process64", "/system/bin",
          "Probe", argv[1], argv[2], (char *)NULL);
    perror("app_process64");
    return 4;
}
