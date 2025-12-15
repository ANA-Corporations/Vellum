import javafx.application.Application;
import javafx.fxml.FXMLLoader;
import javafx.scene.Scene;
import javafx.scene.image.Image;
import javafx.stage.Stage;


public class Main extends Application {
    @Override
    public void start(Stage stage) throws Exception {
        // CHANGED: Load LoginUI instead of ChatUI
        FXMLLoader loader = new FXMLLoader(getClass().getResource("LoginUI.fxml"));
        stage.setScene(new Scene(loader.load()));
        // Load your logo image
        Image logo = new Image(getClass().getResourceAsStream("resources/images/logo.png"));
        // Add it to the stage icons
        stage.getIcons().add(logo);
        stage.setTitle("Vellum - Login"); // Initial Title
        stage.show();
    }

    public static void main(String[] args){
        launch(args);
    }
}
