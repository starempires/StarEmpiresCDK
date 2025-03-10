package com.starempires;

import software.amazon.awscdk.App;
import software.amazon.awscdk.Environment;
import software.amazon.awscdk.StackProps;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.AwsCredentialsProvider;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.services.sts.StsClient;
import software.amazon.awssdk.services.sts.model.GetCallerIdentityResponse;
import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider;

public class StarEmpiresCdkApp {

    private static final String PROFILE_NAME = "default";
    private static final String REGION_NAME = "us-west-2";
    public static void main(final String[] args) {
        App app = new App();

        AwsCredentialsProvider credentialsProvider = DefaultCredentialsProvider.builder()
                .profileName(PROFILE_NAME)
                .build();
//        AwsCredentialsProvider credentialsProvider = StaticCredentialsProvider.create(AwsBasicCredentials.create(
//                "YOUR_ACCESS_KEY_ID", "YOUR_SECRET_ACCESS_KEY"));

        StsClient stsClient = StsClient.builder()
                .credentialsProvider(credentialsProvider)
                .build();

        GetCallerIdentityResponse response = stsClient.getCallerIdentity();
        String account = response.account();

        Environment env = Environment.builder()
                .account(account)
                .region(REGION_NAME)
                .build();

        new StarEmpiresCdkStack(app, "StarEmpiresCdkStack", StackProps.builder()
                // If you don't specify 'env', this stack will be environment-agnostic.
                // Account/Region-dependent features and context lookups will not work,
                // but a single synthesized template can be deployed anywhere.

                // Uncomment the next block to specialize this stack for the AWS Account
                // and Region that are implied by the current CLI configuration.
                .env(env)

                // Uncomment the next block if you know exactly what Account and Region you
                // want to deploy the stack to.
                /*
                .env(Environment.builder()
                        .account("123456789012")
                        .region("us-east-1")
                        .build())
                */

                // For more information, see https://docs.aws.amazon.com/cdk/latest/guide/environments.html
                .build());

        app.synth();
    }
}